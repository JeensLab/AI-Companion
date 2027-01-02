package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.entity.CompanionChunks;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * «Заходи первым»: into the End or the Nether before the player, a step aside from where the player will come out, a call to come, and there he waits
 * until the player is over. The End has one platform for all who come: every scene that waits on it has a batch of its own.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFirstThroughTests {
    private static final int GROUND = 5, ROOM_X = 10, ROOM_Z = 8;

    @AfterBatch(batch = "first_nether")
    public static void afterNether(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    @AfterBatch(batch = "first_nether_wait")
    public static void afterNetherWait(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /**
     * The player comes after him through the portal block itself, which sets the platform anew: he stands beside, on it and out of the blocks, unhurt,
     * and his waiting is over. Shoved to the platform's edge before that he goes back to his place.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "first_end_player")
    public static void onTheEndsPlatformHeIsUnharmedWhenThePlayerComes(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        endRing(h);
        s.oleg.setItem(0, new ItemStack(Items.IRON_SWORD));
        s.order("");
        int[] stage = {0};
        long[] since = {0};
        BlockPos[] post = {null};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity there = s.there(h);
            if (stage[0] == 0) {
                h.assertTrue(s.heard("Я в Крае, на площадке") == 1 && there.onGround() && Math.abs(there.getX() - 100.5) + Math.abs(there.getZ() - .5) > .7, "Not beside the middle: " + there.position());
                h.assertTrue(waits(there) && s.owner.level() == h.getLevel(), "He does not wait");
                h.assertTrue(!s.oleg.autonomyLine().contains("ни оружия"), "Said " + s.oleg.autonomyLine());
                post[0] = there.blockPosition();
                there.teleportTo(102.4, 49, 2.4);
                stage[0] = 1;
            }
            if (stage[0] == 1) {
                h.assertTrue(there.blockPosition().equals(post[0]), "Not back on his place " + post[0].toShortString() + ": " + there.blockPosition());
                // With the player come he only follows, and an idle follower strolls: off the platform onto the End stone a block lower, unharmed, to stay
                // there (3 copies of 64). No stroll here: the platform set anew is what is looked at.
                there.goalSelector.removeAllGoals(goal -> goal instanceof net.minecraft.world.entity.ai.goal.RandomStrollGoal);
                BlockPos portal = h.absolutePos(new BlockPos(16, GROUND + 1, 16));
                s.owner.changeDimension(((EndPortalBlock) Blocks.END_PORTAL).getPortalDestination(h.getLevel(), s.owner, portal));
                since[0] = h.getTick();
                stage[0] = 2;
            }
            h.assertTrue(there.isAlive() && there.getHealth() == there.getMaxHealth() && there.getY() > 48.9 && s.end().noCollision(there), "Harmed: " + there.position() + ", health " + there.getHealth());
            h.assertTrue(h.getTick() - since[0] > 100, "Watched for a while yet");
            h.assertTrue(s.owner.level() == s.end() && !waits(there) && there.isFollowing() && there.distanceTo(s.owner) < 4, "Not with the player: " + there.position());
            h.assertTrue(s.heard("Я в Крае") == 1 && s.heard("Всё ещё жду") == 0, "Said " + s.lines());
            s.close(there);
        });
    }

    /** The game is left and loaded again while he waits: he waits on where he stood and calls once more, no more than that. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "first_end_reload")
    public static void loadedAgainHeWaitsOnAndCallsOnceMore(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        endRing(h);
        s.order("end");
        long[] loadedAt = {0};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity there = s.there(h);
            if (loadedAt[0] == 0) {
                h.assertTrue(s.heard("Я в Крае") == 1 && there.onGround(), "Not come yet");
                CompoundTag saved = new CompoundTag();
                there.saveWithoutId(saved);
                h.assertTrue(saved.getCompound("FirstThrough").getLong("CallAt") >= s.end().getGameTime() + 1200, "Calls again at once: " + saved.getCompound("FirstThrough"));
                saved.getCompound("FirstThrough").putLong("CallAt", s.end().getGameTime() + 20);
                there.discard();
                CompanionEntity loaded = AICompanionMod.COMPANION.get().create(s.end());
                loaded.load(saved);
                h.assertTrue(s.end().addFreshEntity(loaded), "Not loaded");
                loadedAt[0] = h.getTick();
            }
            h.assertTrue(h.getTick() - loadedAt[0] > 200, "Watched for a while yet");
            h.assertTrue(waits(there) && there.getY() > 48.9 && s.heard("Всё ещё жду тебя в Крае") == 1 && s.heard("Я в Крае") == 1, "Said " + s.lines() + " at " + there.position());
            s.close(there);
        });
    }

    /** A stronghold's own portal room, from its door: up the steps and in, never in the lava. With nothing on him he says so and goes. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "first_end_room")
    public static void inAStrongholdsRoomHeGoesInAndNotIntoTheLava(GameTestHelper h) {
        Scene s = scene(h, ROOM_X + 5, ROOM_Z + 2);
        portalRoom(h);
        s.order("");
        h.runAfterDelay(4, () -> h.assertTrue(s.oleg.autonomyLine().contains("ни оружия, ни еды"), "Said «" + s.oleg.autonomyLine() + "»"));
        h.onEachTick(() -> h.assertTrue(!s.oleg.isInLava() && !s.oleg.isOnFire(), "In the lava at " + h.relativePos(s.oleg.blockPosition())));
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity there = s.there(h);
            h.assertTrue(there.getHealth() == there.getMaxHealth() && s.heard("Я в Крае") == 1, "Health " + there.getHealth() + ", said " + s.lines());
            s.close(there);
        });
    }

    /**
     * By the Nether's portal, the ground about it a block lower: out of it and a step aside; shoved back into the portal long after, he is not taken
     * home; «стоп» sent over from this world ends the waiting.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "first_nether")
    public static void heWaitsByTheNethersPortalUntilTheNextOrder(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        netherPortal(h);
        farPortal(h);
        s.order("");
        int[] stage = {0};
        long[] since = {0};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity there = s.there(h);
            h.assertTrue(there.level().dimension() == Level.NETHER && s.heard("Я в Незере, у портала. Заходи!") == 1, "Said " + s.lines());
            if (stage[0] == 0) {
                h.assertTrue(waits(there) && there.isFollowing(), "He does not wait");
                h.assertTrue(there.onGround() && !there.getInBlockState().is(Blocks.NETHER_PORTAL), "He stands in the portal: " + there.position());
                // As if the fifteen seconds after his crossing were over.
                there.setPortalCooldown(0);
                since[0] = h.getTick();
                stage[0] = 1;
            }
            if (stage[0] == 1) {
                h.assertTrue(h.getTick() - since[0] > 5, "A few ticks yet");
                BlockPos portal = BlockPos.betweenClosedStream(there.blockPosition().offset(-2, 0, -2), there.blockPosition().offset(2, 2, 2))
                        .filter(pos -> there.level().getBlockState(pos).is(Blocks.NETHER_PORTAL)).findFirst().orElseThrow().immutable();
                there.teleportTo(portal.getX() + .5, portal.getY(), portal.getZ() + .5);
                since[0] = h.getTick();
                stage[0] = 2;
            }
            if (stage[0] == 2) {
                h.assertTrue(h.getTick() - since[0] > 60, "Watched for a while yet");
                h.assertTrue(waits(there) && CompanionEvents.executeAction(s.owner, "stop", "", 1).success(), "Not waiting, or «стоп» was refused");
                stage[0] = 3;
            }
            h.assertTrue(!waits(there), "«Стоп» did not end it");
            s.close(there);
        });
    }

    /** «Жди» to his call: he waits on, and when the player has come he follows him again. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "first_nether_wait")
    public static void askedToWaitHeWaitsAndFollowsThePlayerWhoCame(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        netherPortal(h);
        farPortal(h);
        s.order("");
        boolean[] told = {false};
        h.succeedWhen(() -> {
            s.keep.run();
            CompanionEntity there = s.there(h);
            if (!told[0]) {
                h.assertTrue(s.heard("Я в Незере") == 1 && there.onGround(), "Not come yet");
                for (String phrase : new String[] {"жди", "жди, я сейчас", "стой там"})
                    h.assertValueEqual(CompanionLocalCommands.route(phrase, "Олег"), "companion stay", "«" + phrase + "»");
                h.assertTrue(CompanionEvents.executeAction(s.owner, CompanionLocalCommands.action("companion stay").type(), "", 1).success(), "«Жди» was refused");
                h.assertTrue(waits(there), "«Жди» ended the waiting");
                s.owner.changeDimension(new net.minecraft.world.level.portal.DimensionTransition((ServerLevel) there.level(), there.position(),
                        net.minecraft.world.phys.Vec3.ZERO, 0, 0, net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING));
                told[0] = true;
            }
            h.assertTrue(!waits(there) && there.isFollowing(), "He does not follow the player who came");
            s.close(there);
        });
    }

    /** With «Работа вдали от игрока» off nothing holds his chunks over there: he does not go first and says why. */
    @GameTest(template = "tall_tree", timeoutTicks = 100, batch = "first_nether")
    public static void withNoWorkFarAwayHeDoesNotGoFirst(GameTestHelper h) {
        Scene s = scene(h, 6, 16);
        netherPortal(h);
        s.owner.getPersistentData().putBoolean(CompanionChunks.CHUNK_LOADING_ENABLED, false);
        var answer = CompanionEvents.executeAction(s.owner, "enter_portal", "", 1);
        h.succeedIf(() -> h.assertTrue(!answer.success() && answer.message().contains("«Работа вдали от игрока» выключена"), "Answered " + answer.message()));
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void goingInTogetherNeedsAnActualPortalOrItsName(GameTestHelper h) {
        var before = CompanionWorkCommands.portalNear;
        try {
            for (boolean near : new boolean[]{false, true}) {
                CompanionWorkCommands.portalNear = () -> near;
                for (String phrase : new String[] {"заходим", "Олег, заходим!", "Давай, заходим."}) {
                    String order = CompanionLocalCommands.route(phrase, "Олег");
                    h.assertTrue(near ? "companion enter_portal".equals(order) : order == null || !order.startsWith("companion enter_portal"),
                            "Wrong portal decision for " + phrase + ", near=" + near);
                }
                for (String phrase : new String[] {"не заходим", "заходим?", "заходим, Олег?", "заходим в дом", "он сказал заходим в портал",
                        "заходим в край деревни", "заходим в портал и копаем", "когда заходим в портал?", "заходим в портал Края?"})
                    h.assertTrue(!String.valueOf(CompanionLocalCommands.route(phrase, "Олег")).startsWith("companion enter_portal"),
                            "Entered on " + phrase);
                h.assertValueEqual(CompanionLocalCommands.route("Олег, заходим в портал Края", "Олег"), "companion enter_portal end", "End");
                h.assertValueEqual(CompanionLocalCommands.route("заходим в Незер", "Олег"), "companion enter_portal nether", "Nether");
            }
        } finally { CompanionWorkCommands.portalNear = before; }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aQuestionAfterHisNameDoesNotSendHimThrough(GameTestHelper h) {
        for (String phrase : new String[] {"иди в край, Олег?", "зайди в портал, Олег?", "войди в незер, Олег?!",
                "пройди через портал Края, Олег?", "Олег, иди в Край?"})
            h.assertTrue(!String.valueOf(CompanionLocalCommands.route(phrase, "Олег")).startsWith("companion enter_portal"),
                    "A question sent him through: " + phrase);
        h.assertValueEqual(CompanionLocalCommands.route("иди в край, Олег!", "Олег"), "companion enter_portal end", "Lost an order");
        h.assertValueEqual(CompanionLocalCommands.route("войди в незер, Олег", "Олег"), "companion enter_portal nether", "Lost the Nether");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void thePhrasesThatSendHimFirst(GameTestHelper h) {
        var before = CompanionWorkCommands.portalNear;
        try {
            for (boolean near : new boolean[] {true, false}) {
                CompanionWorkCommands.portalNear = () -> near;
                for (String phrase : new String[] {"Олег, заходи первым", "давай ты первый", "иди первым", "ты первым, пожалуйста", "зайди туда первым"})
                    h.assertTrue("companion enter_portal".equals(CompanionLocalCommands.route(phrase, "Олег")) == near, "«" + phrase + "», a portal near " + near + ": " + CompanionLocalCommands.route(phrase, "Олег"));
                h.assertTrue(!"companion enter_portal".equals(CompanionLocalCommands.route("не заходи первым", "Олег")), "«Не заходи первым» sent him in");
            }
        } finally { CompanionWorkCommands.portalNear = before; }
        h.assertValueEqual(CompanionLocalCommands.route("заходи первым в портал", "Олег"), "companion enter_portal", "«заходи первым в портал»");
        for (String phrase : new String[] {"зайди в портал края", "прыгай в портал в край", "заходи в край первым", "иди в энд"})
            h.assertValueEqual(CompanionLocalCommands.route(phrase, "Олег"), "companion enter_portal end", "«" + phrase + "»");
        for (String phrase : new String[] {"Олег, ты зайди в портал края, пожалуйста", "иди в край, Олег", "зайди в край, жди там"})
            h.assertValueEqual(CompanionLocalCommands.route(phrase, "Олег"), "companion enter_portal end", "«" + phrase + "»");
        // More than the order, another's name, a retelling, a question: never into the End.
        for (String phrase : new String[] {"возьми меч, иди в край", "добудь дерева, иди в край", "надень броню, зайди в портал края", "Вася, иди в край",
                "он сказал иди в край", "я не говорил иди в край", "зайди в портал края?", "зайди в портал?"})
            h.assertTrue(!String.valueOf(CompanionLocalCommands.route(phrase, "Олег")).startsWith("companion enter_portal"), "«" + phrase + "» sent him in: " + CompanionLocalCommands.route(phrase, "Олег"));
        h.assertValueEqual(CompanionLocalCommands.route("зайди в портал у края обрыва", "Олег"), "companion enter_portal nether", "a portal by a cliff's edge");
        h.assertValueEqual(CompanionLocalCommands.action("companion enter_portal end").item(), "end", "the portal named");
        h.assertValueEqual(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"enter_portal\",\"item\":\"minecraft:the_end\"}]")).getFirst().item(), "end", "the portal named by the model");
        h.succeed();
    }

    /** Oleg by his player in a walled arena, the chunks he will come out in made beforehand: the test server's ticks outrun a fresh chunk. */
    private record Scene(ServerPlayer owner, CompanionEntity oleg, io.netty.channel.embedded.EmbeddedChannel channel, Runnable keep) {
        void order(String where) {
            var answer = CompanionEvents.executeAction(owner, "enter_portal", where, 1);
            if (!answer.success()) throw new net.minecraft.gametest.framework.GameTestAssertException("The order was refused: " + answer.message());
        }
        ServerLevel end() { return owner.server.getLevel(Level.END); }
        CompanionEntity there(GameTestHelper h) {
            for (ServerLevel level : owner.server.getAllLevels())
                if (level != h.getLevel() && level.getEntity(oleg.getUUID()) instanceof CompanionEntity over) return over;
            throw new net.minecraft.gametest.framework.GameTestAssertException("Still at " + h.relativePos(oleg.blockPosition()) + ", " + oleg.getHealth());
        }
        java.util.List<String> lines() {
            var lines = new java.util.ArrayList<String>();
            for (Object packet : channel.outboundMessages())
                if (packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat) lines.add(chat.content().getString());
            return lines;
        }
        long heard(String words) { return lines().stream().filter(line -> line.contains(words)).count(); }
        void close(CompanionEntity there) {
            there.discard();
            owner.server.getPlayerList().remove(owner);
        }
    }

    private static boolean waits(CompanionEntity companion) { return companion.saveWithoutId(new CompoundTag()).contains("FirstThrough"); }

    private static Scene scene(GameTestHelper h, int x, int z) {
        for (int bx = 0; bx < 32; bx++) for (int bz = 0; bz < 32; bz++) for (int y = 0; y <= GROUND + 8; y++)
            h.setBlock(new BlockPos(bx, y, bz), y <= GROUND || bx == 0 || bx == 31 || bz == 0 || bz == 31 ? Blocks.BEDROCK : Blocks.AIR);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), x, GROUND + 1, z);
        var server = h.getLevel().getServer();
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var owner = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var channel = new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, owner, cookie);
        owner.setInvulnerable(true);
        BlockPos stand = h.absolutePos(new BlockPos(x + 1, GROUND + 1, z + 1));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        BlockPos portal = h.absolutePos(new BlockPos(15, GROUND + 2, 16));
        Runnable nether = landing(server.getLevel(Level.NETHER), new ChunkPos(new BlockPos(portal.getX() / 8, 64, portal.getZ() / 8)));
        Runnable end = landing(server.getLevel(Level.END), new ChunkPos(ServerLevel.END_SPAWN_POINT));
        return new Scene(owner, companion, channel, () -> { nether.run(); end.run(); });
    }

    private static Runnable landing(ServerLevel level, ChunkPos at) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.getChunk(at.x + x, at.z + z);
        Runnable keep = () -> level.getChunkSource().addRegionTicket(TicketType.PORTAL, at, 3, at.getWorldPosition());
        keep.run();
        return keep;
    }

    /** An open ring on the ground round x 16, z 16. */
    private static void endRing(GameTestHelper h) {
        for (int x = 14; x <= 18; x++) for (int z = 14; z <= 18; z++) {
            boolean rim = x == 14 || x == 18 || z == 14 || z == 18;
            h.setBlock(new BlockPos(x, GROUND + 1, z), rim ? Blocks.END_PORTAL_FRAME : Blocks.END_PORTAL);
        }
    }

    /** A frame at z 16 lit as the player lights it, or the game keeps no record of the portal. */
    private static void netherPortal(GameTestHelper h) {
        for (int x = 14; x <= 17; x++) for (int y = GROUND + 1; y <= GROUND + 5; y++)
            if (x == 14 || x == 17 || y == GROUND + 1 || y == GROUND + 5) h.setBlock(new BlockPos(x, y, 16), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(15, GROUND + 2, 16), Blocks.FIRE);
        h.assertBlockPresent(Blocks.NETHER_PORTAL, new BlockPos(16, GROUND + 4, 16));
    }

    /** The one he comes out of, on a floor of its own over the Nether's: what the game would find there itself may be a ledge by a lava sea. */
    private static void farPortal(GameTestHelper h) {
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos from = h.absolutePos(new BlockPos(15, GROUND + 2, 16)), foot = new BlockPos(Math.floorDiv(from.getX(), 8), 80, Math.floorDiv(from.getZ(), 8));
        for (BlockPos pos : BlockPos.betweenClosed(foot.offset(-4, -2, -4), foot.offset(5, 6, 4)))
            nether.setBlock(pos, (pos.getY() == foot.getY() - 2 ? Blocks.NETHERRACK : Blocks.AIR).defaultBlockState(), 2);
        for (int x = -1; x <= 2; x++) for (int y = -1; y <= 3; y++)
            if (x == -1 || x == 2 || y == -1 || y == 3) nether.setBlock(foot.offset(x, y, 0), Blocks.OBSIDIAN.defaultBlockState(), 2);
        nether.setBlockAndUpdate(foot, Blocks.FIRE.defaultBlockState());
        h.assertTrue(nether.getBlockState(foot.above(2)).is(Blocks.NETHER_PORTAL), "The far portal is not lit");
    }

    /** The game's own room with its portal open: an eye in every frame, the spawner broken. */
    static void portalRoom(GameTestHelper h) {
        BlockPos corner = h.absolutePos(new BlockPos(ROOM_X, GROUND, ROOM_Z));
        var box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(corner, corner.offset(10, 7, 15));
        new net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces.PortalRoom(0, box, Direction.SOUTH).postProcess(h.getLevel(), h.getLevel().structureManager(),
                h.getLevel().getChunkSource().getGenerator(), h.getLevel().getRandom(), box, new ChunkPos(corner), corner);
        h.setBlock(new BlockPos(ROOM_X + 5, GROUND + 3, ROOM_Z + 6), Blocks.AIR);
        for (int x = 3; x <= 7; x++) for (int z = 8; z <= 12; z++) {
            BlockPos pos = new BlockPos(ROOM_X + x, GROUND + 3, ROOM_Z + z);
            if (h.getBlockState(pos).is(Blocks.END_PORTAL_FRAME)) h.setBlock(pos, h.getBlockState(pos).setValue(EndPortalFrameBlock.HAS_EYE, true));
            else if (x > 3 && x < 7 && z > 8 && z < 12) h.setBlock(pos, Blocks.END_PORTAL);
        }
        h.assertBlockPresent(Blocks.END_PORTAL_FRAME, new BlockPos(ROOM_X + 5, GROUND + 3, ROOM_Z + 12));
    }
}
