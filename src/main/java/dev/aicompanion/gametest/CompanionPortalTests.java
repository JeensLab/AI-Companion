package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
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
        for (String phrase : new String[] {"Олег, зайди в портал", "зайди в этот портал", "иди в портал", "войди в портал", "пройди через портал", "заходи в незер", "зайди в портал, жди там"}) {
            String routed = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue("companion enter_portal".equals(routed), "«" + phrase + "» went to " + routed);
            h.assertTrue("enter_portal".equals(CompanionLocalCommands.action(routed).type()), "«" + phrase + "» is another step");
        }
        for (String phrase : new String[] {"не заходи в портал", "что такое портал", "построй портал", "зайди в портал и жди"})
            h.assertTrue(!"companion enter_portal".equals(CompanionLocalCommands.route(phrase, "Олег")), "«" + phrase + "» sent him in");
        h.assertTrue(CompanionPlanCodec.ACTIONS.contains("enter_portal"), "The model cannot ask for it");
        h.assertTrue(CompanionPlanCodec.decode(plan("[{\\\"action\\\":\\\"come\\\"},{\\\"action\\\":\\\"enter_portal\\\"}]")).actions().size() == 2, "The last step was refused");
        boolean refused = false;
        try { CompanionPlanCodec.decode(plan("[{\\\"action\\\":\\\"enter_portal\\\"},{\\\"action\\\":\\\"wait\\\"}]")); } catch (IllegalStateException expected) { refused = true; }
        h.assertTrue(refused, "A step after the portal was let through");
        h.succeed();
    }

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 8; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            h.setBlock(new BlockPos(x, y, z), y <= GROUND ? Blocks.BEDROCK : border ? Blocks.BEDROCK : Blocks.AIR);
        }
    }

    /** Facing along z: the frame from x 14 to 17, the portal two wide at x 15 and 16, z 16. */
    private static void netherPortal(GameTestHelper h) {
        for (int x = 14; x <= 17; x++) for (int y = GROUND + 1; y <= GROUND + 5; y++)
            if (x == 14 || x == 17 || y == GROUND + 1 || y == GROUND + 5) h.setBlock(new BlockPos(x, y, 16), Blocks.OBSIDIAN);
        for (int x = 15; x <= 16; x++) for (int y = GROUND + 2; y <= GROUND + 4; y++)
            h.setBlock(new BlockPos(x, y, 16), Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X));
    }

    /** The same frame as a player leaves it, lit the way he lights it: fire in the frame makes the portal blocks and the game's record of them. */
    private static void lightPortal(GameTestHelper h) {
        for (int x = 14; x <= 17; x++) for (int y = GROUND + 1; y <= GROUND + 5; y++)
            if (x == 14 || x == 17 || y == GROUND + 1 || y == GROUND + 5) h.setBlock(new BlockPos(x, y, 16), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(15, GROUND + 2, 16), Blocks.FIRE);
        h.assertBlockPresent(Blocks.NETHER_PORTAL, new BlockPos(16, GROUND + 4, 16));
    }

    /**
     * A test server ticks far faster than a fresh Nether generates: he stood hidden in his new chunk for 5.4 s, and 2400 ticks can pass
     * in 4.7. Made here, the wait stops the ticks instead of spending them; the returned ticket, renewed each tick, outlives the game's 300.
     */
    private static Runnable prepareLanding(GameTestHelper h, ServerLevel nether, BlockPos portalCell) {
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

    private static CompanionEntity spawn(GameTestHelper h, int x, int z) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), x, GROUND + 1, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x + 1, GROUND + 1, z + 1));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        return companion;
    }

    /** The player moved next to the portal cell, as he stands the last tick before the game takes him. */
    private static Player stepInto(GameTestHelper h, CompanionEntity companion, BlockPos cell) {
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        BlockPos at = h.absolutePos(cell);
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        return owner;
    }

    /** Two ticks on, so Oleg has seen him there; then the crossing, as the game makes it for a player. */
    private static void leaveFor(GameTestHelper h, Player owner, ServerLevel to, double x, double y, double z) {
        h.runAfterDelay(2, () -> ((net.minecraft.server.level.ServerPlayer) owner).teleportTo(to, x, y, z, 0, 0));
    }
}
