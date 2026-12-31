package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.entity.CompanionChunks;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * After the player through a portal, on foot: the player leaves through the real portal block (a mock player is sent over the way the
 * game sends one), Oleg walks there and the game takes him over, one and the same with all he carries. «Стой» and an order keep him.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPortalTests {
    private static final int GROUND = 5;
    /** A new portal is built up to 16 blocks from the scaled point, one chunk either way; one more for his first steps. */
    private static final int LANDING_CHUNKS = 2;

    @AfterBatch(batch = "portal")
    public static void afterPortal(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void heGoesThroughANetherPortalAfterThePlayer(GameTestHelper h) { followThroughNether(h, 0); }

    /** Fresh from a crossing (he followed, and the player peeked back): the game's wait must not hold him in the portal for good. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void freshFromACrossingHeStillFollowsBack(GameTestHelper h) { followThroughNether(h, 300); }

    private static void followThroughNether(GameTestHelper h, int cooldown) {
        ground(h);
        netherPortal(h);
        CompanionEntity companion = spawn(h, 6, 16);
        companion.setPortalCooldown(cooldown);
        companion.setItem(0, new ItemStack(Items.DIAMOND, 5));
        UUID id = companion.getUUID();
        var server = h.getLevel().getServer();
        var nether = server.getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        Runnable keepLanding = prepareLanding(h, nether, new BlockPos(15, GROUND + 1, 16));
        Player owner = stepInto(h, companion, new BlockPos(15, GROUND + 1, 16));
        leaveFor(h, owner, nether, 0, 100, 0);
        h.succeedWhen(() -> {
            keepLanding.run();
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "Still at " + (h.getLevel().getEntity(id) == null ? "nowhere" : h.getLevel().getEntity(id).blockPosition()));
            h.assertTrue(h.getLevel().getEntity(id) == null, "He is in two worlds");
            CompanionEntity over = (CompanionEntity) nether.getEntity(id);
            h.assertTrue(over.getItem(0).is(Items.DIAMOND) && over.getItem(0).getCount() == 5, "The bag did not come along: " + over.getItem(0));
            h.assertTrue(over.isFollowing(), "He stopped following");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void heGoesThroughAnEndPortalAfterThePlayer(GameTestHelper h) {
        ground(h);
        for (int x = 14; x <= 18; x++) for (int z = 14; z <= 18; z++) {
            boolean rim = x == 14 || x == 18 || z == 14 || z == 18;
            h.setBlock(new BlockPos(x, GROUND + 1, z), rim ? Blocks.END_PORTAL_FRAME : Blocks.END_PORTAL);
        }
        CompanionEntity companion = spawn(h, 6, 16);
        UUID id = companion.getUUID();
        var server = h.getLevel().getServer();
        var end = server.getLevel(Level.END);
        h.assertTrue(end != null, "No End to test with");
        Player owner = stepInto(h, companion, new BlockPos(16, GROUND + 2, 16));
        leaveFor(h, owner, end, 100, 50, 0);
        h.succeedWhen(() -> {
            h.assertTrue(end.getEntity(id) instanceof CompanionEntity, "Still at " + (h.getLevel().getEntity(id) == null ? "nowhere" : h.getLevel().getEntity(id).blockPosition()));
            h.assertTrue(h.getLevel().getEntity(id) == null, "He is in two worlds");
        });
    }

    /** The first way out of the End: the player watches the poem, out of the world but still in it by the list, and the End must not freeze him. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "portal")
    public static void heLeavesTheEndWhileThePlayerWatchesTheCredits(GameTestHelper h) {
        ground(h);
        for (int x = 14; x <= 18; x++) for (int z = 14; z <= 18; z++) {
            boolean rim = x == 14 || x == 18 || z == 14 || z == 18;
            h.setBlock(new BlockPos(x, GROUND + 1, z), rim ? Blocks.END_PORTAL_FRAME : Blocks.END_PORTAL);
        }
        CompanionEntity companion = spawn(h, 9, 16); // Near enough that following him does not walk him into the portal by itself.
        UUID id = companion.getUUID();
        var server = h.getLevel().getServer();
        var end = server.getLevel(Level.END);
        var owner = (net.minecraft.server.level.ServerPlayer) stepInto(h, companion, new BlockPos(16, GROUND + 2, 16));
        h.runAfterDelay(2, owner::showEndCredits);
        h.succeedWhen(() -> {
            h.assertTrue(end.getEntity(id) instanceof CompanionEntity, "Still at " + (h.getLevel().getEntity(id) == null ? "nowhere" : h.getLevel().getEntity(id).blockPosition()));
            server.getPlayerList().remove(owner);
        });
    }

    /** «Стой» holds: the player's way out is seen, and he stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "portal")
    public static void toldToWaitHeStays(GameTestHelper h) {
        ground(h);
        netherPortal(h);
        CompanionEntity companion = spawn(h, 12, 16);
        companion.setFollowing(false);
        UUID id = companion.getUUID();
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos stood = companion.blockPosition();
        Player owner = stepInto(h, companion, new BlockPos(15, GROUND + 1, 16));
        leaveFor(h, owner, nether, 0, 100, 0);
        h.runAtTickTime(200, () -> h.succeedIf(() -> {
            h.assertTrue(h.getLevel().getEntity(id) == companion && nether.getEntity(id) == null, "He left");
            h.assertTrue(companion.blockPosition().distManhattan(stood) <= 2, "He walked to " + companion.blockPosition());
        }));
    }

    /** A portal the player did not take is nobody's way: gone by a command, Oleg stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "portal")
    public static void aPlayerSentByACommandIsNotFollowed(GameTestHelper h) {
        ground(h);
        netherPortal(h);
        CompanionEntity companion = spawn(h, 6, 16);
        UUID id = companion.getUUID();
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        Player owner = stepInto(h, companion, new BlockPos(3, GROUND + 1, 26));
        leaveFor(h, owner, nether, 0, 100, 0);
        h.runAtTickTime(200, () -> h.succeedIf(() -> h.assertTrue(h.getLevel().getEntity(id) == companion && nether.getEntity(id) == null, "He left")));
    }

    /** The player stays: he lights a frame of his own with fire, says «зайди в портал», and Oleg goes in alone with all he carries. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void heEntersAPortalThePlayerLitOnOrder(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h, 6, 16);
        companion.setItem(0, new ItemStack(Items.DIAMOND, 5));
        UUID id = companion.getUUID();
        var server = h.getLevel().getServer();
        var owner = server.getPlayerList().getPlayer(companion.getOwnerId());
        var nether = server.getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        lightPortal(h);
        Runnable keepLanding = prepareLanding(h, nether, new BlockPos(15, GROUND + 2, 16));
        h.runAfterDelay(2, () -> h.assertTrue(CompanionEvents.executeAction(owner, "enter_portal", "", 1).success(), "The order was refused"));
        h.succeedWhen(() -> {
            keepLanding.run();
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "Still at " + (h.getLevel().getEntity(id) == null ? "nowhere" : h.getLevel().getEntity(id).blockPosition()));
            h.assertTrue(h.getLevel().getEntity(id) == null, "He is in two worlds");
            CompanionEntity over = (CompanionEntity) nether.getEntity(id);
            h.assertTrue(over.getItem(0).is(Items.DIAMOND) && over.getItem(0).getCount() == 5, "The bag did not come along: " + over.getItem(0));
            h.assertTrue(owner.level() == h.getLevel(), "The player was sent over too");
        });
    }

    /**
     * A lit portal is no way for his own feet: called to the player behind a wall, the only gap in it a portal (its bottom level with the
     * ground, as he builds them), he stays this side. Strolling by the player he stepped into the one he had just built (in game 08.11).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "portal")
    public static void calledThroughALitPortalHeDoesNotStepIn(GameTestHelper h) {
        ground(h);
        for (int x = 1; x <= 30; x++) for (int y = GROUND + 1; y <= GROUND + 4; y++) if (x < 14 || x > 17) h.setBlock(new BlockPos(x, y, 16), Blocks.STONE);
        for (int x = 14; x <= 17; x++) for (int y = GROUND; y <= GROUND + 4; y++)
            if ((x == 14 || x == 17) != (y == GROUND || y == GROUND + 4)) h.setBlock(new BlockPos(x, y, 16), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(15, GROUND + 1, 16), Blocks.FIRE);
        h.assertBlockPresent(Blocks.NETHER_PORTAL, new BlockPos(16, GROUND + 1, 16));
        CompanionEntity companion = spawn(h, 15, 11);
        UUID id = companion.getUUID();
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        Player owner = stepInto(h, companion, new BlockPos(15, GROUND + 1, 22));
        h.runAfterDelay(2, () -> CompanionEvents.executeAction((net.minecraft.server.level.ServerPlayer) owner, "come", "", 1));
        h.runAtTickTime(300, () -> h.succeedIf(() -> {
            h.assertTrue(h.getLevel().getEntity(id) == companion && nether.getEntity(id) == null, "He went in");
            CompanionPortalBuildTests.putOut(h);
        }));
    }

    /**
     * After the player through a portal he built (its bottom in the ground), from behind it and off its side: the way to the cell
     * behind the portal goes past the lit portal, a wall to his routes, and he still gets there and steps in (in game 09.11, from
     * the Nether, «Не смог дойти до портала» two blocks from it).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void heFollowsThroughAPortalOfHisOwnFromBehindIt(GameTestHelper h) {
        ground(h);
        for (int x = 14; x <= 17; x++) for (int y = GROUND; y <= GROUND + 4; y++)
            if ((x == 14 || x == 17) != (y == GROUND || y == GROUND + 4)) h.setBlock(new BlockPos(x, y, 16), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(15, GROUND + 1, 16), Blocks.FIRE);
        CompanionEntity companion = spawn(h, 18, 15);
        UUID id = companion.getUUID();
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        Runnable keepLanding = prepareLanding(h, nether, new BlockPos(16, GROUND + 1, 16));
        Player owner = stepInto(h, companion, new BlockPos(16, GROUND + 1, 16));
        leaveFor(h, owner, nether, 0, 100, 0);
        h.succeedWhen(() -> {
            keepLanding.run();
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "Still at " + (h.getLevel().getEntity(id) == null ? "nowhere" : h.getLevel().getEntity(id).blockPosition()));
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /**
     * Led to a portal he knows (decided 09.11), the player ran ahead and went through first: he follows through it, as when the player
     * goes first on a walk (review 09.11: the walk to it went on and «Пришли» was said to nobody).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void ledToAPortalHeFollowsThePlayerWhoWentThroughFirst(GameTestHelper h) {
        ground(h);
        for (int x = 24; x <= 27; x++) for (int y = GROUND; y <= GROUND + 4; y++)
            if ((x == 24 || x == 27) != (y == GROUND || y == GROUND + 4)) h.setBlock(new BlockPos(x, y, 26), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(25, GROUND + 1, 26), Blocks.FIRE);
        CompanionEntity companion = spawn(h, 3, 3);
        companion.rememberPlaced(h.absolutePos(new BlockPos(25, GROUND + 1, 26)));
        UUID id = companion.getUUID();
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        Runnable keepLanding = prepareLanding(h, nether, new BlockPos(25, GROUND + 1, 26));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.runAfterDelay(2, () -> h.assertTrue(CompanionEvents.executeAction(owner, "build_portal", "", 1).success(), "The order was refused"));
        h.runAfterDelay(60, () -> leaveFor(h, stepInto(h, companion, new BlockPos(25, GROUND + 1, 26)), nether, 0, 100, 0));
        h.succeedWhen(() -> {
            keepLanding.run();
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "Still at " + (h.getLevel().getEntity(id) == null ? "nowhere" : h.getLevel().getEntity(id).blockPosition()));
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** Led to a portal, the player sent off by a command from where he walked: not that way, he stays (review 09.11). */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "portal")
    public static void ledToAPortalHeStaysWhenThePlayerLeftAnotherWay(GameTestHelper h) {
        ground(h);
        for (int x = 24; x <= 27; x++) for (int y = GROUND; y <= GROUND + 4; y++)
            if ((x == 24 || x == 27) != (y == GROUND || y == GROUND + 4)) h.setBlock(new BlockPos(x, y, 26), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(25, GROUND + 1, 26), Blocks.FIRE);
        CompanionEntity companion = spawn(h, 3, 3);
        companion.rememberPlaced(h.absolutePos(new BlockPos(25, GROUND + 1, 26)));
        UUID id = companion.getUUID();
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.runAfterDelay(2, () -> h.assertTrue(CompanionEvents.executeAction(owner, "build_portal", "", 1).success(), "The order was refused"));
        h.runAfterDelay(40, () -> owner.teleportTo(nether, 0, 100, 0, 0, 0));
        h.runAtTickTime(400, () -> h.succeedIf(() -> {
            h.assertTrue(h.getLevel().getEntity(id) == companion && nether.getEntity(id) == null, "He went through");
            CompanionPortalBuildTests.putOut(h);
        }));
    }

    /**
     * «Пошли домой» in the Nether with no home and no mark there is the walk to the portal they came by; a mark set there wins, one
     * left in the Overworld does not. «Построй портал» there, with one remembered far off, leads to it the same way.
     */
    @GameTest(template = "empty", timeoutTicks = 2400, batch = "nether_way_home")
    public static void goingHomeFromTheNetherIsTheWayToThePortal(GameTestHelper h) {
        Away away = away(h, 0);
        away.whenHeStands(() -> {
            var owner = away.owner();
            var nether = away.nether();
            var unknown = CompanionEvents.executeAction(owner, "go_to_place", "дом", 1);
            h.assertTrue(!unknown.success() && unknown.message().contains("горящий портал"), "With none known: " + unknown.message());
            BlockPos far = away.floor().offset(40, 1, 0);
            var lit = Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.Z);
            for (int z = -1; z <= 2; z++) for (int y = -1; y <= 3; y++)
                nether.setBlockAndUpdate(far.offset(0, y, z), z == -1 || z == 2 || y == -1 || y == 3 ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState());
            for (int z = 0; z <= 1; z++) for (int y = 0; y <= 2; y++) nether.setBlock(far.offset(0, y, z), lit, 18);
            away.companion().rememberPlaced(far);
            for (String order : new String[]{"дом", "портал"}) {
                var led = CompanionEvents.executeAction(owner, "go_to_place", order, 1);
                h.assertTrue(led.success() && led.message().contains("к порталу"), "«" + order + "»: " + led.message());
                CompanionEvents.executeAction(owner, "stop", "", 1);
            }
            var built = CompanionEvents.executeAction(owner, "build_portal", "", 1);
            h.assertTrue(built.success() && built.message().contains("к порталу"), "«Построй портал»: " + built.message());
            CompanionEvents.executeAction(owner, "stop", "", 1);
            var markers = dev.aicompanion.entity.CompanionMarkers.get(nether.getServer());
            markers.add(owner.getUUID(), "портал", Level.OVERWORLD, BlockPos.ZERO, 0);
            var past = CompanionEvents.executeAction(owner, "go_to_place", "портал", 1);
            h.assertTrue(past.success() && past.message().contains("к порталу"), "A mark in the Overworld held him: " + past.message());
            CompanionEvents.executeAction(owner, "stop", "", 1);
            markers.add(owner.getUUID(), "дом", Level.NETHER, away.floor().offset(0, 1, 1), 0);
            var home = CompanionEvents.executeAction(owner, "go_to_place", "дом", 1);
            CompanionEvents.executeAction(owner, "stop", "", 1);
            for (var mark : java.util.List.copyOf(markers.all(owner.getUUID()))) markers.remove(owner.getUUID(), mark.id());
            for (int z = 0; z <= 1; z++) for (int y = 0; y <= 2; y++) nether.setBlockAndUpdate(far.offset(0, y, z), Blocks.AIR.defaultBlockState());
            away.close();
            h.succeedIf(() -> h.assertTrue(home.success() && !home.message().contains("порталу"), "Past the mark of the home there: " + home.message()));
        });
    }

    /** The portal they came by is noted on arrival: asked far from it, he still knows the way back. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void heRemembersThePortalHeCameThrough(GameTestHelper h) {
        ground(h);
        netherPortal(h);
        CompanionEntity companion = spawn(h, 6, 16);
        UUID id = companion.getUUID();
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        Runnable keepLanding = prepareLanding(h, nether, new BlockPos(15, GROUND + 1, 16));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        stepInto(h, companion, new BlockPos(15, GROUND + 1, 16));
        leaveFor(h, owner, nether, 0, 100, 0);
        int[] there = {0};
        h.succeedWhen(() -> {
            keepLanding.run();
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "Still in the Overworld");
            CompanionEntity over = (CompanionEntity) nether.getEntity(id);
            h.assertTrue(++there[0] > 20, "Just arrived");
            // Far from the portal he came out of: nothing to see it by, only what he remembers.
            over.moveTo(over.getX() + 60, over.getY(), over.getZ());
            owner.teleportTo(nether, over.getX(), over.getY(), over.getZ(), 0, 0);
            var back = CompanionEvents.executeAction(owner, "walk_heading", "portal", 0);
            CompanionEvents.executeAction(owner, "stop", "", 1);
            over.moveTo(over.getX() - 60, over.getY(), over.getZ());
            h.assertTrue(back.success(), "Not remembered: " + back.message());
        });
    }

    /** Led back to a portal, the player knew the way and went through first: the walk ends as led, not as lost, and he follows. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void ledBackHeFollowsThePlayerWhoWentThroughFirst(GameTestHelper h) {
        ground(h);
        for (int x = 24; x <= 27; x++) for (int y = GROUND; y <= GROUND + 4; y++)
            if ((x == 24 || x == 27) != (y == GROUND || y == GROUND + 4)) h.setBlock(new BlockPos(x, y, 26), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(25, GROUND + 1, 26), Blocks.FIRE);
        CompanionEntity companion = spawn(h, 3, 3);
        companion.rememberPlaced(h.absolutePos(new BlockPos(25, GROUND + 1, 26)));
        UUID id = companion.getUUID();
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        Runnable keepLanding = prepareLanding(h, nether, new BlockPos(25, GROUND + 1, 26));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.runAfterDelay(2, () -> h.assertTrue(CompanionEvents.executeAction(owner, "walk_heading", "portal", 0).success(), "The order was refused"));
        h.runAfterDelay(20, () -> leaveFor(h, stepInto(h, companion, new BlockPos(25, GROUND + 1, 26)), nether, 0, 100, 0));
        h.succeedWhen(() -> {
            keepLanding.run();
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "Still at " + (h.getLevel().getEntity(id) == null ? "nowhere" : h.getLevel().getEntity(id).blockPosition()) + ": " + companion.getLastTaskResult());
            h.assertTrue(companion.getLastTaskResult().contains("прошёл первым"), "The walk: " + companion.getLastTaskResult());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** Asked in the End, the one place no test beside this one has a Nether portal within his reach. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "portal")
    public static void withNoPortalNearHeSaysSo(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h, 6, 16);
        var server = h.getLevel().getServer();
        var owner = server.getPlayerList().getPlayer(companion.getOwnerId());
        var end = server.getLevel(Level.END);
        h.assertTrue(end != null, "No End to test with");
        owner.teleportTo(end, 30, 80, 0, 0, 0);
        companion.teleportTo(end, 30, 80, 0, java.util.Set.of(), 0, 0);
        h.succeedWhen(() -> {
            var result = CompanionEvents.executeAction(owner, "enter_portal", "", 1);
            h.assertTrue(!result.success() && result.message().contains("портал"), "No refusal: " + result.message());
        });
    }

    /** «Стой» on the way ends the walk: he stays out of the portal the order sent him to. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "portal")
    public static void stoppedOnTheWayHeStaysOut(GameTestHelper h) { stopOnTheWay(h, 20, owner -> CompanionEvents.executeAction(owner, "wait", "", 1)); }

    /** The goal selector looks at a running goal every other tick: a stop on either tick must not reach the walk with no portal. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "portal")
    public static void stoppedOnTheOtherTickHeStaysOut(GameTestHelper h) { stopOnTheWay(h, 21, owner -> CompanionEvents.executeAction(owner, "wait", "", 1)); }

    /** The typed commands reach him past the plan's way in; they stop him as well. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "portal")
    public static void stoppedByTheTypedCommandHeStaysOut(GameTestHelper h) {
        stopOnTheWay(h, 20, owner -> owner.getServer().getCommands().performPrefixedCommand(owner.createCommandSourceStack(), "companion stay"));
    }

    /** The client drops every plan only on the way out of a world: a portal gives it a new level on the same server. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void onlyLeavingTheWorldDropsThePlans(GameTestHelper h) {
        Object world = new Object(), other = new Object();
        h.assertTrue(!CompanionParkLink.leavesWorld(world, world, true), "Another dimension of the same world dropped the plans");
        h.assertTrue(!CompanionParkLink.leavesWorld(null, null, true), "A guest's portal dropped the plans");
        h.assertTrue(CompanionParkLink.leavesWorld(world, world, false), "Leaving for the menu kept the plans");
        h.assertTrue(CompanionParkLink.leavesWorld(world, other, true), "Another world kept the plans");
        h.succeed();
    }

    /** An order in hand when the player goes: «я закончу» is said once, and only what will happen. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "portal")
    public static void busyWithAnOrderHeSaysHeWillFinishIt(GameTestHelper h) { leftAtWork(h, true, "Закончу начатое и останусь здесь", new BlockPos(15, GROUND + 1, 16)); }

    /** The same when the player went by a way he cannot take (another mod's portal, a command). */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "portal")
    public static void busyWithThePlayerGoneAnotherWayHeSaysTheSame(GameTestHelper h) { leftAtWork(h, true, "Закончу начатое и останусь здесь", new BlockPos(3, GROUND + 1, 26)); }

    /** With «Работа вдали от игрока» off nothing holds him: he must not promise to finish. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "portal")
    public static void busyWithNoWorkFarAwayHeSaysItMayBreakOff(GameTestHelper h) { leftAtWork(h, false, "начатое может прерваться", new BlockPos(15, GROUND + 1, 16)); }

    private static void leftAtWork(GameTestHelper h, boolean worksAway, String words, BlockPos leftFrom) {
        ground(h);
        netherPortal(h);
        Heard heard = heard(h);
        CompanionEntity companion = heard.companion;
        var owner = heard.owner;
        owner.getPersistentData().putBoolean(CompanionChunks.CHUNK_LOADING_ENABLED, worksAway);
        h.setBlock(new BlockPos(6, GROUND + 1, 20), Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 2));
        companion.setItem(1, new ItemStack(Items.COAL, 1));
        h.assertTrue(CompanionEvents.executeAction(owner, "smelt_items", "minecraft:raw_iron", 2).success(), "Smelt order not accepted");
        h.runAfterDelay(2, () -> stepInto(h, companion, leftFrom));
        h.runAfterDelay(4, () -> owner.teleportTo(h.getLevel().getServer().getLevel(Level.NETHER), 0, 100, 0, 0, 0));
        h.runAtTickTime(100, () -> h.succeedIf(() -> h.assertTrue(heard.lines(words) == 1, "Said " + heard.lines())));
    }

    /**
     * Gone with no portal of the game's by the place he left from: another mod's portal, whose block the game does not know, or a command.
     * Oleg, who was following, cannot walk after him; he says that he stayed and how to call him, once.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "portal")
    public static void goneByAWayHeCannotTakeHeSaysHeStayed(GameTestHelper h) { goneWithNoPortalBy(h, true, 1); }

    /** Told to wait, he stays as he was told: there is nothing to say. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "portal")
    public static void toldToWaitHeSaysNothingOfIt(GameTestHelper h) { goneWithNoPortalBy(h, false, 0); }

    private static void goneWithNoPortalBy(GameTestHelper h, boolean following, int lines) {
        ground(h);
        netherPortal(h);
        Heard heard = heard(h);
        heard.companion.setFollowing(following);
        leaveFor(h, stepInto(h, heard.companion, new BlockPos(3, GROUND + 1, 26)), h.getLevel().getServer().getLevel(Level.NETHER), 0, 100, 0);
        h.runAtTickTime(100, () -> h.succeedIf(() -> {
            h.assertTrue(heard.lines("/companion summon") == lines && heard.lines("Я остался в прежнем мире") == lines, "Said " + heard.lines());
            h.assertTrue(h.getLevel().getEntity(heard.companion.getUUID()) == heard.companion, "He left");
        }));
    }

    /** Oleg and his player, whose chat the test reads. */
    record Heard(CompanionEntity companion, net.minecraft.server.level.ServerPlayer owner, io.netty.channel.embedded.EmbeddedChannel channel) {
        java.util.List<String> lines() {
            var lines = new java.util.ArrayList<String>();
            for (Object packet : channel.outboundMessages())
                if (packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat) lines.add(chat.content().getString());
            return lines;
        }
        long lines(String words) { return lines().stream().filter(line -> line.contains(words)).count(); }
    }

    static Heard heard(GameTestHelper h) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 6, GROUND + 1, 16);
        var server = h.getLevel().getServer();
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var owner = new net.minecraft.server.level.ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var channel = new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, owner, cookie);
        owner.setInvulnerable(true);
        BlockPos stand = h.absolutePos(new BlockPos(7, GROUND + 1, 17));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        return new Heard(companion, owner, channel);
    }

    /**
     * The player leaves the Nether for home while Oleg stands at a furnace there on a plan: with no player that world stops ticking its
     * entities after 300 ticks. The step in hand is finished, so is the craft after it, the one that needs the player near is refused
     * aloud, and the world sleeps again once he is idle. Alone in its batch: no other test may keep a player in the Nether.
     */
    @GameTest(template = "empty", timeoutTicks = 2400, batch = "empty_nether_order")
    public static void theOrderInHandGoesOnInAWorldThePlayerLeft(GameTestHelper h) {
        Away away = away(h, 2);
        away.companion.setItem(2, new ItemStack(Items.OAK_PLANKS, 4));
        var report = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<String>>();
        away.whenHeStands(() -> {
            report.set(away.link.submit(java.util.List.of(new PlannedAction("smelt_items", 0, 2, "minecraft:raw_iron"),
                    new PlannedAction("craft_item", 0, 1, "minecraft:crafting_table"), new PlannedAction("give_items", 0, 1, "minecraft:iron_ingot")), "test", () -> false));
            h.runAfterDelay(30, away::goHome);
        });
        long[] still = {-1, 0};
        h.succeedWhen(() -> {
            h.assertTrue(report.get() != null && report.get().isDone(), "Still waiting; his ticks " + away.companion.tickCount);
            String said = report.get().join();
            h.assertTrue(away.furnace().getItem(0).isEmpty() && count(away.companion, Items.IRON_INGOT) == 2, "The step was not finished: " + said);
            h.assertTrue(count(away.companion, Items.CRAFTING_TABLE) == 1, "The craft that needs no player was refused: " + said);
            h.assertTrue(said.contains("Я сейчас в другом измерении"), "The step that needs the player was not refused aloud: " + said);
            if (still[0] != away.companion.tickCount) {
                still[0] = away.companion.tickCount;
                still[1] = h.getTick();
            }
            h.assertTrue(h.getTick() - still[1] >= 100, "The idle companion still keeps the world awake");
            away.close();
        });
    }

    /** A batch he has left in the furnaces cooks on the same way, is collected and reported. */
    @GameTest(template = "empty", timeoutTicks = 2400, batch = "empty_nether_batch")
    public static void aParkedBatchCooksOnInAWorldThePlayerLeft(GameTestHelper h) {
        Away away = away(h, 6);
        var report = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<String>>();
        away.whenHeStands(() -> report.set(away.link.submit(java.util.List.of(new PlannedAction("smelt_items", 0, 6, "minecraft:raw_iron")), "test", () -> false)));
        boolean[] left = {false};
        h.onEachTick(() -> {
            if (left[0] || away.companion.batches().summaries().isEmpty()) return;
            left[0] = true;
            away.goHome();
        });
        h.succeedWhen(() -> {
            h.assertTrue(left[0] && report.get().isDone(), "Cooked " + away.furnace().getItem(2) + ", his ticks " + away.companion.tickCount);
            h.assertTrue(count(away.companion, Items.IRON_INGOT) == 6 && away.furnace().getItem(2).isEmpty(), "Not collected: " + report.get().join());
            away.close();
        });
    }

    /** He followed the player away from a cooking batch: the order that waited for it says so, and the batch is his to fetch later. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "empty_nether_left_batch")
    public static void aBatchHeWalkedAwayFromHoldsNothing(GameTestHelper h) {
        ground(h);
        Away away = away(h, 6);
        var report = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<String>>();
        away.whenHeStands(() -> report.set(away.link.submit(java.util.List.of(new PlannedAction("smelt_items", 0, 6, "minecraft:raw_iron")), "test", () -> false)));
        boolean[] left = {false};
        h.onEachTick(() -> {
            if (left[0] || away.companion.batches().summaries().isEmpty()) return;
            left[0] = true;
            away.goHome();
            BlockPos home = h.absolutePos(new BlockPos(8, GROUND + 1, 8));
            away.owner.teleportTo(home.getX() + .5, home.getY(), home.getZ() + .5);
            h.getLevel().getServer().getCommands().performPrefixedCommand(away.owner.createCommandSourceStack(), "companion summon");
        });
        h.succeedWhen(() -> {
            h.assertTrue(left[0] && report.get().isDone(), "Still waiting for the furnace in the other world");
            CompanionEntity now = CompanionEvents.getOwnedCompanion(away.owner);
            h.assertTrue(now.level() == h.getLevel(), "He was not summoned");
            var batches = now.batches().summaries();
            h.assertTrue(batches.size() == 1 && batches.getFirst().orphan(), "The batch: " + batches + " after: " + report.get().join());
            h.assertTrue(report.get().join().contains("в другом измерении"), "Said " + report.get().join());
            now.discard();
            away.close();
        });
    }

    /** Soil is dug with no player in this world: a portal is not a lost player. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "portal")
    public static void theDigGoesOnWhenThePlayerLeaves(GameTestHelper h) {
        ground(h);
        for (int x = 8; x <= 10; x++) h.setBlock(new BlockPos(x, GROUND + 1, 14), Blocks.DIRT);
        CompanionEntity companion = spawn(h, 6, 16);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "gather_dirt", "", 2).success(), "Dig not accepted");
        leaveFor(h, owner, h.getLevel().getServer().getLevel(Level.NETHER), 0, 100, 0);
        h.succeedWhen(() -> h.assertTrue(count(companion, Items.DIRT) >= 2, "Dug " + count(companion, Items.DIRT) + ": " + companion.getLastTaskResult()));
    }

    /** Leading the player somewhere, he does not walk on without him. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "portal")
    public static void heStopsLeadingAPlayerWhoLeftTheWorld(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h, 16, 28);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "walk_heading", "north", 20).success(), "Walk not accepted");
        leaveFor(h, owner, h.getLevel().getServer().getLevel(Level.NETHER), 0, 100, 0);
        h.runAtTickTime(40, () -> h.succeedIf(() -> h.assertTrue(!companion.busyForOrders() && companion.getLastTaskResult().contains("в разных местах"),
                "Walked on: " + companion.getLastTaskResult())));
    }

    /** From another dimension «стоп» and «стой» stop him and say so; what needs the player near is refused with the true reason. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "portal")
    public static void stopFromAnotherDimensionStopsHim(GameTestHelper h) {
        ground(h);
        for (int x = 8; x <= 20; x++) h.setBlock(new BlockPos(x, GROUND + 1, 14), Blocks.DIRT);
        CompanionEntity companion = spawn(h, 6, 16);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "gather_dirt", "", 12).success(), "Dig not accepted");
        leaveFor(h, owner, h.getLevel().getServer().getLevel(Level.NETHER), 0, 100, 0);
        h.runAtTickTime(5, () -> {
            var called = CompanionEvents.executeAction(owner, "come", "", 1);
            h.assertTrue(!called.success() && called.message().startsWith("Я сейчас в другом измерении и сам к тебе не приду"), "Called: " + called.message());
            h.assertTrue(dev.aicompanion.CompanionFailureMessages.explain("come", "План остановлен: " + called.message()).equals(called.message()),
                    "Spoken as " + dev.aicompanion.CompanionFailureMessages.explain("come", called.message()));
            var stopped = CompanionEvents.executeAction(owner, "stop", "", 1);
            h.assertTrue(stopped.success() && !companion.busyForOrders(), "Stop: " + stopped.message());
            var waits = CompanionEvents.executeAction(owner, "wait", "", 1);
            h.succeedIf(() -> h.assertTrue(waits.success(), "Wait: " + waits.message()));
        });
    }

    /** An order he refuses from another dimension costs him nothing: the dig goes on and the queue keeps its orders. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "portal")
    public static void aRefusedCallDropsNeitherTheDigNorTheQueue(GameTestHelper h) {
        ground(h);
        for (int x = 8; x <= 20; x++) h.setBlock(new BlockPos(x, GROUND + 1, 14), Blocks.DIRT);
        CompanionEntity companion = spawn(h, 6, 16);
        var server = h.getLevel().getServer();
        var owner = server.getPlayerList().getPlayer(companion.getOwnerId());
        var link = new CompanionParkLink();
        link.bind(server, owner.getUUID());
        link.submit(java.util.List.of(new PlannedAction("gather_dirt", 0, 12)), "test", () -> false);
        link.submit(java.util.List.of(new PlannedAction("gather_wood", 0, 1)), "test", () -> false);
        h.runAfterDelay(3, () -> {
            h.assertTrue(companion.busyForOrders(), "No dig to lose: " + companion.getLastTaskResult());
            h.assertTrue(link.interrupt(java.util.List.of(new PlannedAction("follow", 0, 1)), () -> {}) == null, "Refused in one world");
        });
        h.runAfterDelay(6, () -> owner.teleportTo(server.getLevel(Level.NETHER), 0, 100, 0, 0, 0));
        h.runAfterDelay(12, () -> {
            for (String phrase : new String[] {"иди за мной", "иди ко мне", "защищай меня"}) {
                String command = CompanionLocalCommands.route(phrase, "Олег");
                h.assertTrue(command != null && CompanionLocalCommands.cancelsPlans(command), "«" + phrase + "» went to " + command);
                String said = link.interrupt(CompanionLocalCommands.actions(command), () -> link.cancelAll(false, false, true));
                h.assertTrue(said != null && said.startsWith("Я сейчас в другом измерении"), "«" + phrase + "»: " + said);
            }
            var where = CompanionEvents.executeAction(owner, "where_going", "", 1);
            h.assertTrue(where.message().startsWith("Я сейчас в другом измерении"), "Where: " + where.message());
        });
        h.runAfterDelay(16, () -> {
            h.assertTrue(companion.busyForOrders(), "The dig was dropped: " + companion.getLastTaskResult());
            h.assertTrue(link.tasks().stream().filter(task -> task.open()).count() == 2, "The queue: " + link.tasks());
            boolean[] ran = {false};
            h.assertTrue(link.interrupt(java.util.List.of(new PlannedAction("stop", 0, 1)), () -> ran[0] = true) == null && ran[0], "«Стоп» was held back");
            link.close();
            companion.stopGatheringForPlayer();
            h.succeed();
        });
    }

    /** With «Работа вдали от игрока» off a remote order would hang unticked: it is refused at once. «Стоп» is still taken. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "portal")
    public static void withNoWorkFarAwayARemoteOrderIsRefusedAtOnce(GameTestHelper h) {
        ground(h);
        h.setBlock(new BlockPos(9, GROUND + 1, 14), Blocks.DIRT);
        CompanionEntity companion = spawn(h, 6, 16);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        owner.getPersistentData().putBoolean(CompanionChunks.CHUNK_LOADING_ENABLED, false);
        leaveFor(h, owner, h.getLevel().getServer().getLevel(Level.NETHER), 0, 100, 0);
        h.runAtTickTime(5, () -> {
            var dig = CompanionEvents.executeAction(owner, "gather_dirt", "", 1);
            h.assertTrue(!dig.success() && dig.message().contains("«Работа вдали от игрока» выключена"), "Dig: " + dig.message());
            h.succeedIf(() -> h.assertTrue(CompanionEvents.executeAction(owner, "stop", "", 1).success(), "Stop refused"));
        });
    }

    /** «Продолжай» for a long goal from another dimension promises only what happens. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "portal")
    public static void aGoalResumedFromAnotherDimensionSaysItWaits(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h, 6, 16);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "pursue_goal", "gear_up", 1).success(), "Goal not accepted");
        h.runAtTickTime(3, () -> CompanionEvents.executeAction(owner, "stop", "", 1));
        h.runAtTickTime(5, () -> owner.teleportTo(h.getLevel().getServer().getLevel(Level.NETHER), 0, 100, 0, 0, 0));
        h.runAtTickTime(10, () -> {
            var resumed = CompanionEvents.executeAction(owner, "goal_resume", "", 1);
            CompanionEvents.executeAction(owner, "goal_cancel", "", 1);
            h.succeedIf(() -> h.assertTrue(resumed.message().contains("когда окажемся в одном мире"), "Resumed: " + resumed.message()));
        });
    }

    /** Wood too is cut with no player in this world. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "portal")
    public static void theWoodIsCutWhenThePlayerLeaves(GameTestHelper h) {
        ground(h);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(10, GROUND + y, 14), Blocks.OAK_LOG);
        CompanionEntity companion = spawn(h, 6, 16);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "gather_wood", "", 2).success(), "Order not accepted");
        leaveFor(h, owner, h.getLevel().getServer().getLevel(Level.NETHER), 0, 100, 0);
        h.succeedWhen(() -> h.assertTrue(count(companion, Items.OAK_LOG) >= 2, "Cut " + count(companion, Items.OAK_LOG) + ": " + companion.getLastTaskResult()));
    }

    private record Away(GameTestHelper h, ServerLevel nether, BlockPos floor, CompanionEntity companion,
                        net.minecraft.server.level.ServerPlayer owner, CompanionParkLink link) {
        /** A fresh Nether chunk takes a while to take him in: the order waits until he ticks there. */
        void whenHeStands(Runnable order) {
            boolean[] given = {false};
            h.onEachTick(() -> {
                // A test server ticks far faster than the chunk's entities are read: the ticks are held back, not spent on the wait.
                if (!given[0] && companion.tickCount == 0) java.util.concurrent.locks.LockSupport.parkNanos(10_000_000);
                if (given[0] || companion.tickCount < 5 || !companion.onGround()) return;
                given[0] = true;
                order.run();
            });
        }
        net.minecraft.world.Container furnace() { return (net.minecraft.world.Container) nether.getBlockEntity(floor.offset(1, 1, 0)); }
        void goHome() {
            BlockPos home = h.absolutePos(BlockPos.ZERO);
            owner.teleportTo(h.getLevel(), home.getX(), home.getY() + 2, home.getZ(), 0, 0);
            h.assertTrue(nether.getForcedChunks().isEmpty(), "A forced chunk holds the Nether awake");
        }
        void close() {
            link.close();
            dev.aicompanion.entity.CompanionChunks.release(companion.getUUID());
            companion.discard();
            h.getLevel().getServer().getPlayerList().remove(owner);
        }
    }

    /** Oleg with raw iron and coal beside a furnace in a closed room of the Nether, his player with him. */
    private static Away away(GameTestHelper h, int iron) {
        var server = h.getLevel().getServer();
        var nether = server.getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        BlockPos origin = h.absolutePos(BlockPos.ZERO);
        BlockPos floor = new BlockPos(origin.getX(), 70, origin.getZ());
        var centre = new net.minecraft.world.level.ChunkPos(floor);
        for (int x = -LANDING_CHUNKS; x <= LANDING_CHUNKS; x++) for (int z = -LANDING_CHUNKS; z <= LANDING_CHUNKS; z++) nether.getChunk(centre.x + x, centre.z + z);
        nether.getChunkSource().addRegionTicket(net.minecraft.server.level.TicketType.PORTAL, centre, 3, floor);
        for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-3, 0, -3), floor.offset(3, 4, 3)))
            nether.setBlockAndUpdate(pos, Math.abs(pos.getX() - floor.getX()) == 3 || Math.abs(pos.getZ() - floor.getZ()) == 3
                    || pos.getY() == floor.getY() || pos.getY() == floor.getY() + 4 ? Blocks.BEDROCK.defaultBlockState() : Blocks.AIR.defaultBlockState());
        nether.setBlockAndUpdate(floor.offset(1, 1, 0), Blocks.FURNACE.defaultBlockState());
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(nether, floor.getX() - 1.5, floor.getY() + 1, floor.getZ() + .5, 0, 0);
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(nether);
        companion.moveTo(floor.getX() + .5, floor.getY() + 1, floor.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        // Registered before he joins: the mock player's login has already given him a companion of its own.
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        h.assertTrue(nether.addFreshEntity(companion), "He was not let into the Nether");
        companion.setLifestyle(true, false); // Work away from the player on, no lines of his own.
        companion.setItem(0, new ItemStack(Items.RAW_IRON, iron));
        companion.setItem(1, new ItemStack(Items.COAL, 2));
        var link = new CompanionParkLink();
        link.bind(server, owner.getUUID());
        return new Away(h, nether, floor, companion, owner, link);
    }

    private static int count(CompanionEntity companion, net.minecraft.world.item.Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        return count;
    }

    private static void stopOnTheWay(GameTestHelper h, int stopAt, java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> stop) {
        ground(h);
        CompanionEntity companion = spawn(h, 6, 16);
        UUID id = companion.getUUID();
        var server = h.getLevel().getServer();
        var owner = server.getPlayerList().getPlayer(companion.getOwnerId());
        var nether = server.getLevel(Level.NETHER);
        lightPortal(h);
        h.runAfterDelay(2, () -> h.assertTrue(CompanionEvents.executeAction(owner, "enter_portal", "", 1).success(), "The order was refused"));
        h.runAfterDelay(stopAt, () -> stop.accept(owner));
        h.runAtTickTime(300, () -> h.succeedIf(() -> {
            h.assertTrue(h.getLevel().getEntity(id) == companion && nether.getEntity(id) == null, "He left");
            h.assertTrue(companion.blockPosition().distManhattan(h.absolutePos(new BlockPos(15, GROUND + 2, 16))) > 2, "He walked on to the portal: " + companion.blockPosition());
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void thePhrasesThatSendHimIn(GameTestHelper h) {
        for (String phrase : new String[] {"Олег, зайди в портал", "зайди в этот портал", "иди в портал", "войди в портал", "пройди через портал", "зайди в портал, жди там"}) {
            String routed = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue("companion enter_portal".equals(routed), "«" + phrase + "» went to " + routed);
            h.assertTrue("enter_portal".equals(CompanionLocalCommands.action(routed).type()), "«" + phrase + "» is another step");
        }
        for (String phrase : new String[] {"не заходи в портал", "что такое портал", "построй портал", "зайди в портал и жди", "не заходи в край", "не заходи первым в незер", "зайди в край деревни"})
            h.assertTrue(!String.valueOf(CompanionLocalCommands.route(phrase, "Олег")).startsWith("companion enter_portal"), "«" + phrase + "» sent him in");
        h.assertValueEqual(CompanionLocalCommands.route("заходи в незер", "Олег"), "companion enter_portal nether", "«заходи в незер»");
        h.assertTrue(CompanionPlanCodec.ACTIONS.contains("enter_portal"), "The model cannot ask for it");
        h.assertTrue(CompanionPlanCodec.decode(plan("[{\\\"action\\\":\\\"come\\\"},{\\\"action\\\":\\\"enter_portal\\\"}]")).actions().size() == 2, "The last step was refused");
        boolean refused = false;
        try { CompanionPlanCodec.decode(plan("[{\\\"action\\\":\\\"enter_portal\\\"},{\\\"action\\\":\\\"wait\\\"}]")); } catch (IllegalStateException expected) { refused = true; }
        h.assertTrue(refused, "A step after the portal was let through");
        // Two tool calls of one answer are one plan.
        h.assertTrue(CompanionPlanCodec.decode(twoCalls("come", "enter_portal")).actions().size() == 2, "The portal in the last call was refused");
        refused = false;
        try { CompanionPlanCodec.decode(twoCalls("enter_portal", "wait")); } catch (IllegalStateException expected) { refused = true; }
        h.assertTrue(refused, "A call after the portal's was let through");
        h.succeed();
    }

    /** What the wording adds to the model's plan goes before the portal: any later step would end the walk into it. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void nothingIsAddedAfterThePortal(GameTestHelper h) {
        h.assertValueEqual(amended(MAKE_A_SWORD_AND_GO, SWORD_AND_PORTAL).stream().map(PlannedAction::type).toList(),
                java.util.List.of("craft_item", "give_items", "enter_portal"), "the steps with the hand-over");
        h.assertValueEqual(amended("поставь сундук, сложи в него все вещи и зайди в портал", "[{\"action\":\"enter_portal\"}]").stream().map(PlannedAction::type).toList(),
                java.util.List.of("place_block", "store_items", "enter_portal"), "the steps with the chest");
        h.succeed();
    }

    /** «Сделай мне меч и зайди в портал»: the player has his sword, and Oleg is in the Nether. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void heHandsTheSwordOverAndGoesIn(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h, 6, 16);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 2));
        companion.setItem(1, new ItemStack(Items.STICK));
        h.setBlock(new BlockPos(5, GROUND + 1, 14), Blocks.CRAFTING_TABLE);
        UUID id = companion.getUUID();
        var server = h.getLevel().getServer();
        var owner = server.getPlayerList().getPlayer(companion.getOwnerId());
        var nether = server.getLevel(Level.NETHER);
        lightPortal(h);
        Runnable keepLanding = prepareLanding(h, nether, new BlockPos(15, GROUND + 2, 16));
        var link = new CompanionParkLink();
        link.bind(server, owner.getUUID());
        h.runAfterDelay(2, () -> link.submit(amended(MAKE_A_SWORD_AND_GO, SWORD_AND_PORTAL), "test", () -> false));
        h.succeedWhen(() -> {
            keepLanding.run();
            int given = owner.getInventory().countItem(Items.STONE_SWORD) + h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    owner.getBoundingBox().inflate(6), item -> item.getItem().is(Items.STONE_SWORD)).size();
            h.assertTrue(given == 1, "Swords the player got: " + given + ", " + companion.getLastTaskResult());
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "The sword is given, he is still here: " + companion.blockPosition() + ", " + link.tasks());
            link.close();
        });
    }

    private static final String MAKE_A_SWORD_AND_GO = "сделай мне каменный меч и зайди в портал",
            SWORD_AND_PORTAL = "[{\"action\":\"craft_item\",\"item\":\"minecraft:stone_sword\",\"count\":1},{\"action\":\"enter_portal\"}]";

    /** The model's steps with what the player's wording adds to them. */
    private static java.util.List<PlannedAction> amended(String said, String steps) {
        return CompanionPlanRequirements.apply(said, new CompanionReply("", CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString(steps)))).actions();
    }

    /** One answer of the model with two calls of the plan tool, a step in each. */
    private static com.google.gson.JsonObject twoCalls(String first, String second) {
        var answer = plan("[{\\\"action\\\":\\\"" + first + "\\\"}]");
        answer.getAsJsonArray("tool_calls").addAll(plan("[{\\\"action\\\":\\\"" + second + "\\\"}]").getAsJsonArray("tool_calls"));
        return answer;
    }

    static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 8; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            h.setBlock(new BlockPos(x, y, z), y <= GROUND ? Blocks.BEDROCK : border ? Blocks.BEDROCK : Blocks.AIR);
        }
    }

    /** Facing along z: the frame from x 14 to 17, the portal two wide at x 15 and 16, z 16. */
    static void netherPortal(GameTestHelper h) {
        for (int x = 14; x <= 17; x++) for (int y = GROUND + 1; y <= GROUND + 5; y++)
            if (x == 14 || x == 17 || y == GROUND + 1 || y == GROUND + 5) h.setBlock(new BlockPos(x, y, 16), Blocks.OBSIDIAN);
        for (int x = 15; x <= 16; x++) for (int y = GROUND + 2; y <= GROUND + 4; y++)
            h.setBlock(new BlockPos(x, y, 16), Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X));
    }

    /** The same frame as a player leaves it, lit the way he lights it: fire in the frame makes the portal blocks and the game's record of them. */
    static void lightPortal(GameTestHelper h) {
        for (int x = 14; x <= 17; x++) for (int y = GROUND + 1; y <= GROUND + 5; y++)
            if (x == 14 || x == 17 || y == GROUND + 1 || y == GROUND + 5) h.setBlock(new BlockPos(x, y, 16), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(15, GROUND + 2, 16), Blocks.FIRE);
        h.assertBlockPresent(Blocks.NETHER_PORTAL, new BlockPos(16, GROUND + 4, 16));
    }

    /**
     * A test server ticks far faster than a fresh Nether generates: he stood hidden in his new chunk for 5.4 s, and 2400 ticks can pass
     * in 4.7. Made here, the wait stops the ticks instead of spending them; the returned ticket, renewed each tick, outlives the game's 300.
     */
    static Runnable prepareLanding(GameTestHelper h, ServerLevel nether, BlockPos portalCell) {
        BlockPos portal = h.absolutePos(portalCell);
        net.minecraft.world.level.ChunkPos landing = new net.minecraft.world.level.ChunkPos(new BlockPos(portal.getX() / 8, 64, portal.getZ() / 8));
        for (int x = -LANDING_CHUNKS; x <= LANDING_CHUNKS; x++) for (int z = -LANDING_CHUNKS; z <= LANDING_CHUNKS; z++) nether.getChunk(landing.x + x, landing.z + z);
        Runnable keep = () -> nether.getChunkSource().addRegionTicket(net.minecraft.server.level.TicketType.PORTAL, landing, 3, landing.getWorldPosition());
        keep.run();
        return keep;
    }

    private static com.google.gson.JsonObject plan(String steps) {
        return com.google.gson.JsonParser.parseString("{\"content\":null,\"tool_calls\":[{\"function\":{\"name\":\"queue_companion_plan\",\"arguments\":\"{\\\"steps\\\":" + steps + "}\"}}]}").getAsJsonObject();
    }

    static CompanionEntity spawn(GameTestHelper h, int x, int z) { return spawn(h, x, GROUND + 1, z); }

    static CompanionEntity spawn(GameTestHelper h, int x, int y, int z) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), x, y, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x + 1, y, z + 1));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        return companion;
    }

    /** The player moved next to the portal cell, as he stands the last tick before the game takes him. */
    static Player stepInto(GameTestHelper h, CompanionEntity companion, BlockPos cell) {
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        BlockPos at = h.absolutePos(cell);
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        return owner;
    }

    /** Two ticks on, so Oleg has seen him there; then the crossing, as the game makes it for a player. */
    static void leaveFor(GameTestHelper h, Player owner, ServerLevel to, double x, double y, double z) {
        h.runAfterDelay(2, () -> ((net.minecraft.server.level.ServerPlayer) owner).teleportTo(to, x, y, z, 0, 0));
    }
}
