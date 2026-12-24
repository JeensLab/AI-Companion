package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlaceSpeech;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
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
        h.assertTrue(marked != null && marked.startsWith("companion place go"), "With a marker of that name routed as " + marked);
        var noMarker = CompanionPlaceSpeech.parse("Олег, веди к адской крепости", "Олег", List.of("дача"), true);
        h.assertTrue(noMarker.kind() == CompanionPlaceSpeech.Kind.NONE, "Asked about a marker: " + noMarker.question());
        h.assertTrue(CompanionCourse.valid("fortress") && !CompanionCourse.valid("fortress:village") && !CompanionCourse.valid("bastion"), "The items of a plan");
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
        h.onEachTick(() -> { if (ran[0]++ > 5) c.setDeltaMovement(ran[0] <= 30 ? -.25 : .25, c.getDeltaMovement().y, 0); });
        h.startSequence().thenExecuteAfter(28, () -> h.assertTrue(c.getY() == h.absolutePos(new BlockPos(3, 5, 3)).getY() && c.getX() < edge + .3, "Not held at the edge: " + c.position()))
                .thenWaitUntil(() -> h.assertTrue(c.getX() > edge + 1 && c.onGround() && c.getY() < h.absolutePos(new BlockPos(3, 4, 3)).getY(), "Held at a step down too: " + c.position()))
                .thenExecute(() -> h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt")).thenSucceed();
    }

    /** A stone floor over bedrock with a bedrock border; he stands at (START_X, 2, LINE), the player behind him. */
    private static CompanionEntity arena(GameTestHelper h) {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean border = x == 0 || x == 127 || z == 0 || z == 127;
            h.setBlock(new BlockPos(x, 1, z), border ? Blocks.BEDROCK : Blocks.STONE);
            if (border) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), START_X, 2, LINE);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(START_X - 3, 2, LINE));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(60);
        return companion;
    }

    private static void lava(GameTestHelper h, int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.LAVA);
    }

    private static BoundingBox piece(GameTestHelper h, int x0, int x1, int z0, int z1) {
        return BoundingBox.fromCorners(h.absolutePos(new BlockPos(x0, 2, z0)), h.absolutePos(new BlockPos(x1, 9, z1)));
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    /** The order, with the player three blocks behind him all the way. */
    private static long lead(GameTestHelper h, CompanionEntity c) {
        ServerPlayer player = owner(h, c);
        var accepted = CompanionEvents.executeAction(player, "walk_heading", "fortress", 0);
        h.assertTrue(accepted.success() && accepted.message().contains("к адской крепости"), "Not accepted: " + accepted.message());
        h.onEachTick(() -> player.teleportTo(c.getX() - 3, c.getY(), c.getZ()));
        return c.activeWorkId();
    }

    private static CompanionActionResult finished(GameTestHelper h, CompanionEntity c, long id) {
        CompanionActionResult result = c.workResult(id);
        h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult() + " at " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString());
        return result;
    }
}
