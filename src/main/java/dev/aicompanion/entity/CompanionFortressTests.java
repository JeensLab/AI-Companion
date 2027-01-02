package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlaceSpeech;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * «Веди к адской крепости» (walk_heading fortress, CompanionSites): in the Nether he reads on the game's own map where the nearest one
 * stands and leads the player there. The world of a GameTest has no buildings, so the walks have the pieces of theirs put in.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFortressTests {
    private static final int START_X = 20, LINE = 64;

    /** Which fortress is told by the word beside it; a marker named so is the player's own place; a question, a refusal and more than one order are not this one. */
    @GameTest(template = "empty")
    public static void fortressesAreHeard(GameTestHelper h) {
        String[][] said = {
                {"Олег, веди к адской крепости", "fortress"}, {"отведи меня в адскую крепость", "fortress"}, {"найди адскую крепость", "fortress"},
                {"веди к крепости незера", "fortress"}, {"найди крепость в Незере", "fortress"},
                {"Олег, веди к крепости", "fortress_here"}, {"пойдём в крепость", "fortress_here"}, {"найди крепость", "fortress_here"}, {"отведи меня в крепость", "fortress_here"},
                {"веди к крепости Края", "stronghold"}, {"брось око", "stronghold"}};
        for (String[] pair : said) {
            String routed = CompanionLocalCommands.route(pair[0], "Олег");
            h.assertTrue(("companion work walk_heading 0 " + pair[1]).equals(routed), "«" + pair[0] + "» routed as " + routed);
        }
        for (String other : new String[]{"где крепость?", "ты видел крепость?", "не веди к крепости", "не ходи в адскую крепость", "веди к крепости?", "построй крепость",
                "веди к адской крепости и убей ифрита", "крепость далеко"}) {
            String routed = CompanionLocalCommands.route(other, "Олег");
            h.assertTrue(routed == null || !routed.contains("walk_heading"), "«" + other + "» routed as " + routed);
        }
        var markers = List.of("адская крепость");
        String marked = CompanionLocalCommands.route("Олег, веди к адской крепости", "Олег", markers, true);
        h.assertTrue(marked != null && marked.startsWith("companion place lead"), "With a marker of that name routed as " + marked);
        var noMarker = CompanionPlaceSpeech.parse("Олег, веди к адской крепости", "Олег", List.of("дача"), true);
        h.assertTrue(noMarker.kind() == CompanionPlaceSpeech.Kind.NONE, "Asked about a marker: " + noMarker.question());
        // A marker with no «адская» in its name is not the fortress of the Nether, asked for by that word.
        for (String nether : new String[]{"веди к адской крепости", "найди крепость в Незере", "отведи меня в крепость незера"}) {
            var river = List.of("крепость у реки", "крепость");
            String routed = CompanionLocalCommands.route(nether, "Олег", river, true);
            h.assertTrue("companion work walk_heading 0 fortress".equals(routed), "«" + nether + "» with a marker routed as " + routed);
        }
        var beside = CompanionPlaceSpeech.parse("иди к крепости у незерского портала", "Олег", List.of("крепость"), true);
        h.assertTrue("крепость".equals(beside.name()), "Past the marker beside the portal: " + beside);
        for (String own : new String[]{"крепость Незера", "адская крепость", "крепость в аду"}) {
            String routed = CompanionLocalCommands.route("веди к адской крепости", "Олег", List.of("крепость у реки", own), true);
            h.assertTrue(routed == null || !routed.contains("walk_heading"), "Past the marker «" + own + "»: " + routed);
        }
        String bare = CompanionLocalCommands.route("веди к крепости", "Олег", List.of("крепость у реки"), true);
        h.assertTrue(bare == null || !bare.contains("walk_heading"), "Past the marker of a bare «крепость»: " + bare);
        h.assertTrue(CompanionCourse.valid("fortress") && !CompanionCourse.valid("fortress:village") && !CompanionCourse.valid("bastion"), "The items of a plan");
        h.succeed();
    }

    /**
     * Game 31.12: at the fortress he asked «Веди к спавнеру ифритов…», the player read it as a phrase to give him, and was told to mark a place.
     * His request now says who leads.
     */
    @GameTest(template = "empty")
    public static void theSpawnerIsLedToByThePlayer(GameTestHelper h) {
        h.assertTrue(CompanionPreyFloors.LEAD.contains("Отведи меня") && CompanionPreyFloors.LEAD.contains("я за тобой") && !CompanionPreyFloors.LEAD.contains("Веди"),
                "Who leads: " + CompanionPreyFloors.LEAD);
        h.succeed();
    }

    /** «Крепость» is the one of the world they are in; the other is refused with where it is, no eye thrown; so is a world with no buildings and the switch off. */
    @GameTest(template = "empty")
    public static void theFortressOfAnotherWorldIsRefusedHonestly(GameTestHelper h) {
        CompanionEntity here = h.spawn(AICompanionMod.COMPANION.get(), 3, 2, 3);
        here.setItem(0, new net.minecraft.world.item.ItemStack(Items.ENDER_EYE));
        refused(h, here, "fortress", "в Незере");
        h.assertTrue(here.work.items.countCarried(Items.ENDER_EYE) == 1, "An eye was thrown for the fortress of the Nether");
        CompanionEntity there = AICompanionMod.COMPANION.get().create(h.getLevel().getServer().getLevel(Level.NETHER));
        // The test server's worlds have no buildings: the answer is about them, so the bare word was taken for the Nether's.
        refused(h, there, "fortress_here", "построек нет");
        refused(h, there, "stronghold", "Око Края в Незере не летит");
        CompanionSites.setOn(there, false);
        refused(h, there, "fortress", "«Находит постройки» выключено");
        there.discard();
        h.succeed();
    }

    private static void refused(GameTestHelper h, CompanionEntity c, String item, String why) {
        var answer = c.work.course.begin(item, 0);
        h.assertTrue(answer != null && !answer.success() && answer.message().contains(why), item + ": " + (answer == null ? "accepted" : answer.message()));
    }

    /** To the nearest piece of it, not to where it begins, round a lake of lava on the straight way. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void heLeadsToTheNearestPieceRoundTheLava(GameTestHelper h) {
        CompanionEntity c = arena(h);
        lava(h, 40, 60, 30, 90);
        c.work.course.sites.arena = List.of(piece(h, 110, 120, 110, 120), piece(h, 90, 96, LINE - 3, LINE + 3));
        long id = lead(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.success() && result.message().contains("Пришли") && result.message().contains("крепость"), result.message());
            BlockPos at = c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO));
            h.assertTrue(Math.hypot(Math.max(0, 90 - at.getX()), Math.max(0, Math.abs(at.getZ() - LINE) - 3)) <= 9, "Not by the piece: " + at.toShortString());
            h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt on the way: " + c.getHealth());
        });
    }

    /** Lava from side to side: he says so, on which side it is and how far about; the same order again is taken again, not refused for what he met. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 4000)
    public static void lavaWithNoWayRoundIsToldAndNotHeldAgainstTheNextOrder(GameTestHelper h) {
        CompanionEntity c = arena(h);
        lava(h, 40, 60, 1, 126);
        c.work.course.sites.arena = List.of(piece(h, 90, 96, LINE - 3, LINE + 3));
        long id = lead(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("лава") && result.message().contains("восток") && result.message().matches(".* \\d+0 .*"), result.message());
            h.assertTrue(c.isAlive() && !c.isInLava(), "He is in the lava");
            h.assertTrue(CompanionEvents.executeAction(owner(h, c), "walk_heading", "fortress", 0).success(), "The next order refused: " + c.getLastTaskResult());
        });
    }

    /** By it already: he says so and stays; none near: he says that. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 200)
    public static void byTheFortressAlreadyHeSaysSoAndStays(GameTestHelper h) {
        CompanionEntity c = arena(h);
        c.work.course.sites.arena = List.of(new BoundingBox(h.absolutePos(new BlockPos(START_X + 4, 22, LINE)).getX(), c.blockPosition().getY() + 20, c.blockPosition().getZ() - 3,
                c.blockPosition().getX() + 10, c.blockPosition().getY() + 30, c.blockPosition().getZ() + 3));
        BlockPos from = c.blockPosition();
        long id = lead(h, c);
        h.startSequence().thenWaitUntil(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.success() && result.message().contains("уже на месте") && result.message().contains("выше на 20"), result.message());
            h.assertTrue(c.blockPosition().distManhattan(from) <= 2, "He walked: " + c.blockPosition());
        }).thenExecute(() -> {
            c.work.course.sites.arena = List.of();
            h.assertTrue(CompanionEvents.executeAction(owner(h, c), "walk_heading", "fortress", 0).success(), "Not accepted: " + c.getLastTaskResult());
        }).thenWaitUntil(() -> h.assertTrue(!c.isWorking() && c.getLastTaskResult().contains("поблизости нет"), c.getLastTaskResult())).thenSucceed();
    }

    /** Carried by his run to the edge of a ledge over lava he stops there, as a player crouches; a step down to a floor is not held. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 200)
    public static void hisRunDoesNotCarryHimOffALedgeIntoLava(GameTestHelper h) {
        for (int x = 0; x <= 6; x++) for (int z = 1; z <= 5; z++) for (int y = 1; y <= 2; y++)
            h.setBlock(new BlockPos(x, y, z), y == 2 && x >= 1 && x <= 2 && z >= 2 && z <= 4 ? Blocks.LAVA : Blocks.STONE);
        for (int z = 2; z <= 4; z++) h.setBlock(new BlockPos(3, 4, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 3, 5, 3);
        double edge = h.absolutePos(new BlockPos(3, 5, 3)).getX();
        int[] ran = {0};
        // Burning hurts him on the way and throws nobody: he is held all the same.
        h.runAfterDelay(5, () -> c.hurt(c.damageSources().onFire(), 1));
        h.onEachTick(() -> { if (ran[0]++ > 5) c.setDeltaMovement(ran[0] <= 30 ? -.25 : .25, c.getDeltaMovement().y, 0); });
        h.startSequence().thenExecuteAfter(28, () -> h.assertTrue(c.getY() == h.absolutePos(new BlockPos(3, 5, 3)).getY() && c.getX() < edge + .3, "Not held at the edge: " + c.position()))
                .thenWaitUntil(() -> h.assertTrue(c.getX() > edge + 1 && c.onGround() && c.getY() < h.absolutePos(new BlockPos(3, 4, 3)).getY(), "Held at a step down too: " + c.position()))
                .thenExecute(() -> h.assertTrue(c.getHealth() == c.getMaxHealth() - 1, "Hurt beyond the burn: " + c.getHealth())).thenSucceed();
    }

    /** A floor he can take under part of him is where he comes down, lava under it beside or not; lava over that floor holds him. */
    @GameTest(template = "tall_tree", skyAccess = true)
    public static void aFloorUnderPartOfHimIsNoEdge(GameTestHelper h) {
        box(h, 4, 1, 4, 12, 14, 12, Blocks.AIR);
        box(h, 4, 1, 4, 12, 1, 12, Blocks.STONE);
        h.setBlock(new BlockPos(7, 9, 8), Blocks.STONE);
        h.setBlock(new BlockPos(8, 2, 9), Blocks.LAVA);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 7, 10, 8);
        c.setNoAi(true);
        BlockPos at = h.absolutePos(new BlockPos(7, 10, 8));
        c.setPos(at.getX() + .5, at.getY(), at.getZ() + 1);
        Vec3 step = new Vec3(1, 0, 0);
        for (int floor : new int[]{6, 3}) {
            h.setBlock(new BlockPos(8, floor, 8), Blocks.STONE);
            h.assertTrue(CompanionLava.heldAtEdge(c, step).equals(step), "Held over a floor " + (9 - floor) + " down");
            h.setBlock(new BlockPos(8, floor, 8), Blocks.AIR);
        }
        h.setBlock(new BlockPos(8, 3, 8), Blocks.STONE);
        h.setBlock(new BlockPos(8, 8, 9), Blocks.LAVA);
        h.assertTrue(CompanionLava.heldAtEdge(c, step).x == 0, "Not held: lava lies over the floor");
        c.discard();
        h.succeed();
    }

    /** A way along a strip one wide, corner after corner over lava: held at its edge he still comes to the end of it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "fortress_ledges", skyAccess = true)
    public static void heKeepsToAZigzagOverLava(GameTestHelper h) {
        box(h, 1, 0, 1, 30, 0, 30, Blocks.BEDROCK);
        box(h, 1, 1, 1, 30, 8, 30, Blocks.AIR);
        box(h, 1, 1, 1, 30, 1, 30, Blocks.LAVA);
        for (int i = 0; i <= 31; i++) for (int side : new int[]{0, 31}) { box(h, i, 0, side, i, 3, side, Blocks.BEDROCK); box(h, side, 0, i, side, 3, i, Blocks.BEDROCK); }
        int x = 3, z = 3;
        for (int leg = 0; leg < 16; leg++)
            for (int i = 0; i < 3; i++) { h.setBlock(new BlockPos(x, 2, z), Blocks.STONE); if (leg % 2 == 0) x++; else z++; }
        h.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
        CompanionEntity c = comesTo(h, new BlockPos(3, 3, 3), new BlockPos(x, 3, z));
        h.succeedWhen(() -> h.assertTrue(c.isAlive() && !c.isInLava() && c.distanceTo(owner(h, c)) <= 5,
                "At " + h.relativePos(c.blockPosition()).toShortString() + " " + c.getLastTaskResult()));
    }

    /** Three down onto a beam one wide, a deadly drop on both sides of it: a step of his way, not an edge to stop at. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "fortress_ledges", skyAccess = true)
    public static void heStepsThreeDownOntoABeam(GameTestHelper h) {
        box(h, 2, 0, 2, 29, 0, 29, Blocks.BEDROCK);
        box(h, 2, 1, 2, 29, 44, 29, Blocks.AIR);
        box(h, 4, 33, 4, 6, 33, 20, Blocks.STONE);
        box(h, 7, 30, 12, 20, 30, 12, Blocks.STONE);
        box(h, 20, 30, 10, 26, 30, 14, Blocks.STONE);
        CompanionEntity c = comesTo(h, new BlockPos(5, 34, 5), new BlockPos(24, 31, 12));
        h.succeedWhen(() -> h.assertTrue(c.isAlive() && c.distanceTo(owner(h, c)) <= 6,
                "At " + h.relativePos(c.blockPosition()).toShortString() + " " + c.getLastTaskResult()));
    }

    /** The portal of a real stronghold hangs over its own lava (StrongholdPieces.PortalRoom): he steps into it all the same. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "fortress_portal")
    public static void heStepsIntoAPortalOverItsLava(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 4, 31, Blocks.BEDROCK);
        box(h, 1, 5, 1, 30, 12, 30, Blocks.AIR);
        for (int x = 14; x <= 18; x++) for (int z = 14; z <= 18; z++) {
            boolean rim = x == 14 || x == 18 || z == 14 || z == 18;
            if (!rim) { h.setBlock(new BlockPos(x, 3, z), Blocks.LAVA); h.setBlock(new BlockPos(x, 4, z), Blocks.AIR); }
            h.setBlock(new BlockPos(x, 5, z), rim ? Blocks.END_PORTAL_FRAME : Blocks.END_PORTAL);
        }
        CompanionEntity c = withPlayer(h, new BlockPos(6, 5, 16), new BlockPos(6, 5, 16));
        c.setFollowing(true);
        var id = c.getUUID();
        var end = h.getLevel().getServer().getLevel(Level.END);
        ServerPlayer player = owner(h, c);
        BlockPos in = h.absolutePos(new BlockPos(16, 6, 16));
        player.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        h.runAfterDelay(2, () -> player.teleportTo(end, 100, 50, 0, 0, 0));
        h.succeedWhen(() -> h.assertTrue(end.getEntity(id) instanceof CompanionEntity, "Not through the portal: " + c.getLastTaskResult()));
    }

    /** The floor for the next point lies by a chunk that is not there: looking for lava round it must not make the server load it. */
    @GameTest(template = "empty")
    public static void lookingForAPointLoadsNoChunk(GameTestHelper h) {
        var level = h.getLevel();
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 3, 2, 3);
        c.setNoAi(true);
        int cx = c.blockPosition().getX() >> 4, cz = c.blockPosition().getZ() >> 4;
        while (level.getChunkSource().getChunkNow(cx + 1, cz) != null) cx++;
        int edge = (cx << 4) + 14, y = level.getMaxBuildHeight() - 1;
        while (y > level.getMinBuildHeight() && level.getBlockState(new BlockPos(edge, y, (cz << 4) + 8)).isAir()) y--;
        c.setPos(edge - 48 + .5, y + 1, (cz << 4) + 8.5);
        var sites = c.work.course.sites;
        sites.arena = List.of(new BoundingBox(edge + 300, y + 1, (cz << 4) + 4, edge + 320, y + 9, (cz << 4) + 12));
        h.assertTrue(c.work.course.begin("fortress", 0) == null, "Refused");
        sites.floors(level, new int[][]{{48, 0}});
        h.assertTrue(level.getChunkSource().getChunkNow(cx + 1, cz) == null, "The chunk beyond was loaded within the tick");
        c.discard();
        h.succeed();
    }

    /** A blow throws him over the edge as it would a player, off the ground or along it; on his own run after one he is held again. */
    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 300)
    public static void aBlowThrowsHimOffALedge(GameTestHelper h) {
        box(h, 0, 1, 0, 20, 8, 20, Blocks.AIR);
        box(h, 0, 1, 0, 20, 1, 20, Blocks.STONE);
        box(h, 1, 2, 1, 5, 2, 19, Blocks.LAVA);
        for (int z : new int[]{4, 7, 10, 16}) box(h, 6, 4, z - 1, 16, 4, z + 1, Blocks.STONE);
        CompanionEntity bounced = h.spawn(AICompanionMod.COMPANION.get(), 9, 5, 4), pushed = h.spawn(AICompanionMod.COMPANION.get(), 9, 5, 10),
                back = h.spawn(AICompanionMod.COMPANION.get(), 9, 5, 16), shot = h.spawn(AICompanionMod.COMPANION.get(), 7, 5, 7);
        double edge = h.absolutePos(new BlockPos(6, 5, 4)).getX(), top = h.absolutePos(new BlockPos(6, 5, 4)).getY();
        boolean[] over = {false, false};
        h.runAfterDelay(10, () -> {
            struck(h, bounced, 3);
            bounced.setDeltaMovement(-.9, .45, 0);
            struck(h, pushed, 3);
            pushed.setDeltaMovement(-2.2, 0, 0);
            struck(h, back, -3);
            back.setDeltaMovement(.4, .45, 0);
            struck(h, shot, 3);
            shot.setDeltaMovement(-.25, 0, 0); // a hit that does not lift him: his armour took the push
        });
        h.onEachTick(() -> {
            over[0] |= bounced.getX() < edge && bounced.getY() < top - .5;
            over[1] |= pushed.getX() < edge && pushed.getY() < top - .5;
            if (h.getTick() > 10) shot.setDeltaMovement(-.25, shot.getDeltaMovement().y, 0);
            if (h.getTick() > 45) back.setDeltaMovement(-.25, back.getDeltaMovement().y, 0);
        });
        h.runAfterDelay(110, () -> {
            h.assertTrue(over[0], "Held in the air at the edge after a blow: " + bounced.position());
            h.assertTrue(over[1], "Held at the edge against a push: " + pushed.position());
            h.assertTrue(back.getY() == top && back.getX() < edge + .3, "His run after a blow took him off: " + back.position());
            h.assertTrue(shot.getY() == top && shot.getX() < edge + .3, "His run after a hit that did not lift him took him off: " + shot.position());
            h.succeed();
        });
    }

    /** A blow from {@code east} blocks to the east of him. */
    private static void struck(GameTestHelper h, CompanionEntity c, int east) {
        var type = h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                .getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK);
        h.assertTrue(c.hurt(new net.minecraft.world.damagesource.DamageSource(type, c.position().add(east, 0, 0)), 1), "Not hurt");
    }

    /** Lava at the level of his feet and lava below the ledge hold him whichever side it is on, in whatever order the cells are looked at. */
    @GameTest(template = "tall_tree", skyAccess = true)
    public static void lavaHoldsHimOnEverySide(GameTestHelper h) {
        box(h, 4, 1, 4, 16, 14, 16, Blocks.AIR);
        h.setBlock(new BlockPos(10, 9, 10), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 10, 10, 10);
        c.setNoAi(true);
        BlockPos at = h.absolutePos(new BlockPos(10, 10, 10));
        c.setPos(at.getX() + .5, at.getY(), at.getZ() + .5);
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos beside = new BlockPos(10, 9, 10).relative(side);
            h.setBlock(beside, Blocks.STONE);
            h.setBlock(beside.above(), Blocks.LAVA);
            Vec3 into = new Vec3(side.getStepX() * .5, 0, side.getStepZ() * .5);
            h.assertTrue(!CompanionLava.heldAtEdge(c, into).equals(into), "Walked into lava at his feet to the " + side);
            h.setBlock(beside.above(), Blocks.AIR);
            h.setBlock(beside, Blocks.AIR);
            h.setBlock(beside.below(), Blocks.LAVA);
            Vec3 off = new Vec3(side.getStepX(), 0, side.getStepZ());
            h.assertTrue(!CompanionLava.heldAtEdge(c, off).equals(off), "Walked off over lava below to the " + side);
            h.setBlock(beside.below(), Blocks.AIR);
        }
        c.discard();
        h.succeed();
    }

    /** The ground where the next points lie is still loading: he stands and waits for it, not off to a side and not «no way». */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void heWaitsForTheGroundAheadAndDoesNotGoAside(GameTestHelper h) {
        CompanionEntity c = arena(h);
        c.work.course.sites.arena = List.of(piece(h, 90, 96, LINE - 3, LINE + 3));
        int loaded = h.absolutePos(new BlockPos(30, 2, 0)).getX();
        c.work.course.sites.unloaded = at -> at.getX() >= loaded;
        BlockPos from = c.blockPosition();
        long id = lead(h, c);
        h.startSequence().thenExecuteAfter(120, () -> {
            h.assertTrue(c.isWorking(), "Gave up: " + c.getLastTaskResult());
            h.assertTrue(c.blockPosition().distManhattan(from) <= 2, "Went off before the ground ahead was there: " + c.blockPosition().subtract(from));
            c.work.course.sites.unloaded = at -> false;
        }).thenWaitUntil(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.success() && result.message().contains("Пришли"), result.message());
        }).thenSucceed();
    }

    /** Waited for and come, and walled in all the same: there is no way, and that is what he says. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void groundThatCameWithNoWayIsNotCalledUnloaded(GameTestHelper h) {
        CompanionEntity c = arena(h);
        walled(h);
        c.work.course.sites.arena = List.of(piece(h, 90, 96, LINE - 3, LINE + 3));
        int loaded = h.absolutePos(new BlockPos(60, 2, 0)).getX();
        c.work.course.sites.unloaded = at -> at.getX() >= loaded;
        long id = lead(h, c);
        h.startSequence().thenExecuteAfter(120, () -> {
            h.assertTrue(c.isWorking(), "Gave up: " + c.getLastTaskResult());
            c.work.course.sites.unloaded = at -> false;
        }).thenWaitUntil(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("Дальше не пройти"), result.message());
        }).thenSucceed();
    }

    /** Ground that never loads (past how far the server sees) is waited for a minute, then told as it is. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void groundThatNeverLoadsIsToldAfterAMinute(GameTestHelper h) {
        CompanionEntity c = arena(h);
        walled(h);
        c.work.course.sites.arena = List.of(piece(h, 90, 96, LINE - 3, LINE + 3));
        int loaded = h.absolutePos(new BlockPos(60, 2, 0)).getX();
        c.work.course.sites.unloaded = at -> at.getX() >= loaded;
        long id = lead(h, c);
        h.startSequence().thenExecuteAfter(120, () -> h.assertTrue(c.isWorking(), "Gave up: " + c.getLastTaskResult())).thenWaitUntil(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("не прогрузилась") && h.getTick() >= 1100, h.getTick() + " " + result.message());
        }).thenSucceed();
    }

    /** Game 0101b (448): «пришли» eight blocks from its bricks, in a pocket of netherrack. He goes on till he stands on its floor. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void besideTheFortressHeGoesOnToItsFloor(GameTestHelper h) {
        CompanionEntity c = arena(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        corridor(h, Blocks.NETHER_BRICKS);
        c.work.course.sites.arena = List.of(piece(h, START_X + 5, START_X + 11, LINE - 4, LINE + 4, 7));
        long id = lead(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            BlockPos at = c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO));
            h.assertTrue(result.success() && result.message().contains("крепость"), result.message());
            h.assertTrue(at.getX() >= START_X + 5 && at.getY() == 3 && h.getBlockState(at.below()).is(Blocks.NETHER_BRICKS),
                    "Not on its floor: " + at.toShortString() + " " + result.message());
        });
    }

    /** As the game's: a buried corridor open into the rock, its floor too high to walk to. He cuts his way up to it; its bricks stay. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 4000)
    public static void aFloorAboveInTheRockIsClimbedTo(GameTestHelper h) { climbed(h, 3, 64, false); }

    /** A floor one brick thick over the rock, eight up and twelve up, with blocks in the bag and with none. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 6000)
    public static void aThinFloorEightUpIsClimbedTo(GameTestHelper h) { climbed(h, -8, 64, false); }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 6000)
    public static void aThinFloorEightUpIsClimbedToWithNoBlocks(GameTestHelper h) { climbed(h, -8, 0, false); }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void aThinFloorTwelveUpIsClimbedTo(GameTestHelper h) { climbed(h, -12, 64, false); }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void aThinFloorTwelveUpIsClimbedToWithNoBlocks(GameTestHelper h) { climbed(h, -12, 0, false); }

    /** «Стоп» in the middle of the climb, then «продолжай»: he still comes up to the floor. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void stoppedOnTheClimbAndToldToGoOn(GameTestHelper h) { climbed(h, -8, 64, true); }

    /** {@code rise} blocks from his feet to the floor; negative: the floor is one brick thick with netherrack under it. */
    private static void climbed(GameTestHelper h, int rise, int blocks, boolean stop) {
        CompanionEntity c = arena(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        if (blocks > 0) c.setItem(1, new ItemStack(Items.COBBLESTONE, blocks));
        int up = Math.abs(rise), floor = 1 + up, roof = floor + 4;
        box(h, START_X + 2, 2, LINE - 5, START_X + 4, roof + 1, LINE + 5, Blocks.NETHERRACK);
        box(h, START_X + 5, 2, LINE - 4, START_X + 11, floor, LINE + 4, rise < 0 ? Blocks.NETHERRACK : Blocks.NETHER_BRICKS);
        box(h, START_X + 5, floor, LINE - 4, START_X + 11, floor, LINE + 4, Blocks.NETHER_BRICKS);
        for (int side : new int[]{-4, 4}) box(h, START_X + 5, floor + 1, LINE + side, START_X + 11, roof, LINE + side, Blocks.NETHER_BRICKS);
        box(h, START_X + 11, floor + 1, LINE - 4, START_X + 11, roof, LINE + 4, Blocks.NETHER_BRICKS);
        box(h, START_X + 5, roof, LINE - 4, START_X + 11, roof, LINE + 4, Blocks.NETHER_BRICKS);
        c.work.course.sites.arena = List.of(new BoundingBox(h.absolutePos(new BlockPos(START_X + 5, floor, LINE - 4)).getX(),
                h.absolutePos(new BlockPos(0, floor, 0)).getY(), h.absolutePos(new BlockPos(0, 0, LINE - 4)).getZ(), h.absolutePos(new BlockPos(START_X + 11, 0, 0)).getX(),
                h.absolutePos(new BlockPos(0, roof + 1, 0)).getY(), h.absolutePos(new BlockPos(0, 0, LINE + 4)).getZ()));
        int bricks = bricks(h, roof);
        long[] id = {lead(h, c)};
        int[] step = {0};
        h.onEachTick(() -> {
            if (!stop) return;
            if (step[0] == 0 && c.blockPosition().getY() >= h.absolutePos(new BlockPos(0, 4, 0)).getY()) {
                CompanionEvents.executeAction(owner(h, c), "stop", "", 0);
                step[0] = 1;
            } else if (step[0] > 0 && step[0]++ == 100) {
                var on = CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 0);
                h.assertTrue(on.success() && c.isWorking(), "Did not go on: " + on.message());
                id[0] = c.activeWorkId();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(!stop || step[0] > 101, "Not stopped and led again yet: " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)));
            CompanionActionResult result = finished(h, c, id[0]);
            BlockPos at = c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO));
            h.assertTrue(result.success() && result.message().contains("Пришли"), result.message() + " at " + at.toShortString());
            h.assertTrue(at.getX() >= START_X + 5 && at.getY() == floor + 1 && h.getBlockState(at.below()).is(Blocks.NETHER_BRICKS),
                    "Not on its floor: " + at.toShortString() + " " + result.message());
            h.assertTrue(bricks(h, roof) == bricks, "Bricks broken: " + (bricks - bricks(h, roof)));
        });
    }

    private static int bricks(GameTestHelper h, int roof) {
        int count = 0;
        for (int x = START_X + 5; x <= START_X + 11; x++) for (int y = 2; y <= roof; y++) for (int z = LINE - 4; z <= LINE + 4; z++)
            if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.NETHER_BRICKS)) count++;
        return count;
    }

    /** An open deck of bricks in the air far over him, the ground under it: the climb goes onto it (448, review). */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void anOpenDeckTwentySixUpIsClimbedTo(GameTestHelper h) { deck(h, 26, START_X + 5, false); }

    /** The same over lava, six cells from the shore. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void anOpenDeckOverLavaThirteenUpIsClimbedTo(GameTestHelper h) { deck(h, 13, START_X + 9, true); }

    /** A floor one brick thick over the rock, twenty six up. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 10000)
    public static void aThinFloorTwentySixUpIsClimbedTo(GameTestHelper h) { climbed(h, -26, 192, false); }

    private static void deck(GameTestHelper h, int up, int x0, boolean overLava) {
        CompanionEntity c = arena(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        for (int slot = 1; slot <= 3; slot++) c.setItem(slot, new ItemStack(Items.NETHERRACK, 64));
        if (overLava) lava(h, START_X + 3, x0 + 12, LINE - 10, LINE + 10);
        int floor = 1 + up;
        box(h, x0, floor, LINE - 4, x0 + 6, floor, LINE + 4, Blocks.NETHER_BRICKS);
        c.work.course.sites.arena = List.of(piece(h, x0, x0 + 6, LINE - 4, LINE + 4, floor + 5));
        long id = lead(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            BlockPos at = c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO));
            h.assertTrue(result.success() && at.getY() == floor + 1 && h.getBlockState(at.below()).is(Blocks.NETHER_BRICKS),
                    "Not on the deck: " + at.toShortString() + " " + result.message());
        });
    }

    /** Ordered right by it, the player then far off: he waits, and goes on in once the player is back. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void orderedRightByItThePlayerGoneOffIsWaitedFor(GameTestHelper h) {
        CompanionEntity c = arena(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        corridor(h, Blocks.NETHER_BRICKS);
        c.work.course.sites.arena = List.of(piece(h, START_X + 5, START_X + 11, LINE - 4, LINE + 4, 7));
        ServerPlayer player = owner(h, c);
        var accepted = CompanionEvents.executeAction(player, "walk_heading", "fortress", 0);
        h.assertTrue(accepted.success(), accepted.message());
        long id = c.activeWorkId();
        var away = net.minecraft.world.phys.Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(START_X, 2, LINE + 40)));
        h.onEachTick(() -> {
            if (h.getTick() < 200) player.teleportTo(away.x, away.y, away.z);
            else player.teleportTo(c.getX() - 1, c.getY(), c.getZ());
            if (h.getTick() < 200 && h.getTick() > 2) h.assertTrue(c.isWorking(), "Gave up: " + c.getLastTaskResult());
        });
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(h.getTick() > 200 && result.success() && result.message().contains("крепость"), result.message());
        });
    }

    /** Its floor far under him with no way down: still come to, and how far down it is said. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void aFloorBelowWithNoWayDownIsToldSo(GameTestHelper h) {
        CompanionEntity c = arena(h);
        box(h, START_X - 5, 2, LINE - 5, START_X + 5, 25, LINE + 5, Blocks.BEDROCK);
        box(h, START_X - 4, 26, LINE - 5, START_X + 4, 28, LINE + 5, Blocks.AIR);
        box(h, START_X + 5, 2, LINE - 4, START_X + 11, 2, LINE + 4, Blocks.NETHER_BRICKS);
        var stand = h.absolutePos(new BlockPos(START_X, 26, LINE));
        c.setPos(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.work.course.sites.arena = List.of(piece(h, START_X + 5, START_X + 11, LINE - 4, LINE + 4, 30));
        long id = lead(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.success() && result.message().contains("ниже на 23"), result.message() + " at " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)));
        });
    }

    /** No way in at all: he says so and the walk ends, in bounded time. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void aFortressWithNoWayInIsToldSo(GameTestHelper h) {
        CompanionEntity c = arena(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        corridor(h, Blocks.NETHER_BRICKS);
        c.work.course.sites.arena = List.of(piece(h, START_X + 5, START_X + 11, LINE - 4, LINE + 4, 7));
        box(h, START_X + 3, 2, LINE - 8, START_X + 3, 12, LINE + 8, Blocks.BEDROCK);
        box(h, START_X + 13, 2, LINE - 8, START_X + 13, 12, LINE + 8, Blocks.BEDROCK);
        for (int side : new int[]{-8, 8}) box(h, START_X + 3, 2, LINE + side, START_X + 13, 12, LINE + side, Blocks.BEDROCK);
        box(h, START_X + 3, 12, LINE - 8, START_X + 13, 12, LINE + 8, Blocks.BEDROCK);
        long id = lead(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("внутрь отсюда не зайти"), result.message());
        });
    }

    /** Behind a bank of netherrack, a corridor of the fortress open at its far end: its floor one block up, the pieces its box. */
    private static void corridor(GameTestHelper h, Block bricks) {
        box(h, START_X + 2, 2, LINE - 4, START_X + 4, 5, LINE + 4, Blocks.NETHERRACK);
        box(h, START_X + 5, 2, LINE - 4, START_X + 11, 2, LINE + 4, bricks);
        for (int side : new int[]{-4, 4}) box(h, START_X + 5, 3, LINE + side, START_X + 11, 5, LINE + side, bricks);
        box(h, START_X + 5, 3, LINE - 4, START_X + 5, 5, LINE + 4, bricks);
        box(h, START_X + 5, 6, LINE - 4, START_X + 11, 6, LINE + 4, bricks);
    }

    private static void box(GameTestHelper h, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) h.setBlock(new BlockPos(x, y, z), block);
    }

    /** A companion with his player, both put where they are said to be. */
    static CompanionEntity withPlayer(GameTestHelper h, BlockPos he, BlockPos them) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), he);
        var player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(them);
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return c;
    }

    private static CompanionEntity comesTo(GameTestHelper h, BlockPos from, BlockPos to) {
        CompanionEntity c = withPlayer(h, from, to);
        c.setSearchRadius(60);
        CompanionEvents.executeAction(owner(h, c), "come", "", 1);
        return c;
    }

    /** A stone floor over bedrock with a bedrock border; he stands at (START_X, 2, LINE), the player behind him. */
    static CompanionEntity arena(GameTestHelper h) {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean border = x == 0 || x == 127 || z == 0 || z == 127;
            h.setBlock(new BlockPos(x, 1, z), border ? Blocks.BEDROCK : Blocks.STONE);
            if (border) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        CompanionEntity companion = withPlayer(h, new BlockPos(START_X, 2, LINE), new BlockPos(START_X - 3, 2, LINE));
        companion.setSearchRadius(60);
        return companion;
    }

    /** Bedrock three blocks round his place. */
    private static void walled(GameTestHelper h) {
        for (int i = -3; i <= 3; i++) for (int y = 2; y <= 4; y++) {
            h.setBlock(new BlockPos(START_X - 3, y, LINE + i), Blocks.BEDROCK);
            h.setBlock(new BlockPos(START_X + 3, y, LINE + i), Blocks.BEDROCK);
            h.setBlock(new BlockPos(START_X + i, y, LINE - 3), Blocks.BEDROCK);
            h.setBlock(new BlockPos(START_X + i, y, LINE + 3), Blocks.BEDROCK);
        }
    }

    private static void lava(GameTestHelper h, int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.LAVA);
    }

    private static BoundingBox piece(GameTestHelper h, int x0, int x1, int z0, int z1, int top) {
        return BoundingBox.fromCorners(h.absolutePos(new BlockPos(x0, 2, z0)), h.absolutePos(new BlockPos(x1, top, z1)));
    }

    private static BoundingBox piece(GameTestHelper h, int x0, int x1, int z0, int z1) {
        return BoundingBox.fromCorners(h.absolutePos(new BlockPos(x0, 2, z0)), h.absolutePos(new BlockPos(x1, 9, z1)));
    }

    static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    /** The order, with the player three blocks behind him all the way. */
    private static long lead(GameTestHelper h, CompanionEntity c) {
        ServerPlayer player = owner(h, c);
        var accepted = CompanionEvents.executeAction(player, "walk_heading", "fortress", 0);
        h.assertTrue(accepted.success() && accepted.message().contains("к адской крепости"), "Not accepted: " + accepted.message());
        h.onEachTick(() -> player.teleportTo(c.getX() - 3, c.getY(), c.getZ()));
        return c.activeWorkId();
    }

    static CompanionActionResult finished(GameTestHelper h, CompanionEntity c, long id) {
        CompanionActionResult result = c.workResult(id);
        h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult() + " at " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString());
        return result;
    }
}
