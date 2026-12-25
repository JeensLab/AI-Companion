package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.entity.CompanionFortressTests.arena;
import static dev.aicompanion.entity.CompanionFortressTests.finished;
import static dev.aicompanion.entity.CompanionFortressTests.owner;

/** «Веди к порталу» (walk_heading portal, CompanionSites): back to a portal he has been by. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWayBackTests {
    private static final int LINE = 64;

    /** The way back is heard; a question, a refusal, a second order, going in and the player's own marker «портал» are other things. */
    @GameTest(template = "empty")
    public static void theWayBackIsHeard(GameTestHelper h) {
        for (String said : new String[]{"Олег, веди к порталу", "отведи меня к порталу", "пойдём назад к порталу", "вернёмся к порталу",
                "доведи нас до нашего портала", "выведи из незера", "Олег, выведи нас из ада, пожалуйста"}) {
            String routed = CompanionLocalCommands.route(said, "Олег");
            h.assertTrue("companion work walk_heading 0 portal".equals(routed), "«" + said + "» routed as " + routed);
        }
        for (String other : new String[]{"где портал?", "не веди к порталу", "веди к порталу?", "построй портал", "иди в портал",
                "веди к порталу и набери лавы", "не выводи из незера", "порталы скучные"}) {
            String routed = CompanionLocalCommands.route(other, "Олег");
            h.assertTrue(routed == null || !routed.contains("walk_heading"), "«" + other + "» routed as " + routed);
        }
        var markers = List.of("портал у базы");
        String marked = CompanionLocalCommands.route("веди к порталу", "Олег", markers, true);
        h.assertTrue(marked == null || !marked.contains("walk_heading"), "Past the marker: " + marked);
        String out = CompanionLocalCommands.route("выведи из незера", "Олег", markers, true);
        h.assertTrue("companion work walk_heading 0 portal".equals(out), "«выведи из незера» with a marker: " + out);
        h.assertTrue(CompanionCourse.valid("portal") && !CompanionCourse.valid("portal:village"), "The item of a plan");
        h.succeed();
    }

    /** With none remembered he says so; in the End he says where the way out is, and promises nothing. */
    @GameTest(template = "empty")
    public static void withNoPortalKnownHeSaysSo(GameTestHelper h) {
        var server = h.getLevel().getServer();
        refused(h, AICompanionMod.COMPANION.get().create(server.getLevel(Level.NETHER)), "Не знаю, где тут горящий портал");
        refused(h, AICompanionMod.COMPANION.get().create(server.getLevel(Level.END)), "Из Края");
        h.succeed();
    }

    private static void refused(GameTestHelper h, CompanionEntity c, String why) {
        var answer = c.work.course.begin("portal", 0);
        h.assertTrue(answer != null && !answer.success() && answer.message().contains(why), "Said: " + (answer == null ? "accepted" : answer.message()));
        c.discard();
    }

    /** Of two he remembers, to the nearer one, and no farther than its threshold; «стоп» ends the walk, the same order takes it up again. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400, batch = "way_back_nearer")
    public static void heLeadsToTheNearerPortal(GameTestHelper h) {
        CompanionEntity c = arena(h);
        c.rememberObserved(portal(h, 110, 110));
        BlockPos near = portal(h, 80, LINE);
        c.rememberObserved(near);
        long[] id = {lead(h, c)};
        h.runAfterDelay(20, () -> {
            h.assertTrue(CompanionEvents.executeAction(owner(h, c), "stop", "", 1).success() && !c.isWorking(), "Not stopped: " + c.getLastTaskResult());
            id[0] = order(h, c);
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 25, "Not taken up again yet");
            CompanionActionResult result = finished(h, c, id[0]);
            h.assertTrue(result.success() && result.message().equals(CompanionPortalBuild.LED), result.message());
            h.assertTrue(c.blockPosition().closerThan(near, 6), "Not by the nearer one: " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString());
            h.assertTrue(!h.getLevel().getBlockState(c.blockPosition()).is(Blocks.NETHER_PORTAL), "He stepped in");
        });
    }

    /** Put out while he leads there: said as it is. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1200, batch = "way_back_gone")
    public static void aPortalGoneOnTheWayIsToldSo(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = portal(h, 100, LINE);
        c.rememberObserved(portal);
        long id = lead(h, c);
        h.runAfterDelay(20, () -> {
            h.assertTrue(c.isWorking(), "Ended early: " + c.getLastTaskResult());
            h.getLevel().setBlock(portal, Blocks.AIR.defaultBlockState(), 3);
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 25, "Still lit");
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().equals("Портала там больше нет."), result.message());
        });
    }

    /** The portal is kept with his other places: over a save and over his death, no field of the save new. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 200, batch = "way_back_memory")
    public static void thePortalIsRememberedOverASaveAndADeath(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = portal(h, 80, LINE);
        c.rememberObserved(portal);
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        CompanionEntity loaded = AICompanionMod.COMPANION.get().create(h.getLevel()), heir = AICompanionMod.COMPANION.get().create(h.getLevel());
        loaded.readAdditionalSaveData(saved);
        heir.inheritMemory(c.nbt.memory());
        h.assertTrue(loaded.knownPlaces(CompanionPortalBuild.PORTAL).contains(portal), "Lost over a save");
        h.assertTrue(heir.knownPlaces(CompanionPortalBuild.PORTAL).contains(portal), "Lost with his death");
        loaded.discard();
        heir.discard();
        h.succeed();
    }

    /** A lit frame across the walk, its bottom in the floor; the cell of it that is walked to. */
    private static BlockPos portal(GameTestHelper h, int x, int z) {
        for (int dz = -1; dz <= 2; dz++) for (int y = 1; y <= 5; y++)
            if (dz == -1 || dz == 2 || y == 1 || y == 5) h.setBlock(new BlockPos(x, y, z + dz), Blocks.OBSIDIAN);
        var lit = Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.Z);
        for (int dz = 0; dz <= 1; dz++) for (int y = 2; y <= 4; y++) h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, z + dz)), lit, 18);
        return h.absolutePos(new BlockPos(x, 2, z));
    }

    private static long order(GameTestHelper h, CompanionEntity c) {
        var accepted = CompanionEvents.executeAction(owner(h, c), "walk_heading", "portal", 0);
        h.assertTrue(accepted.success() && accepted.message().contains("к порталу"), "Not accepted: " + accepted.message());
        return c.activeWorkId();
    }

    /** The order, with the player three blocks behind him all the way. */
    private static long lead(GameTestHelper h, CompanionEntity c) {
        var player = owner(h, c);
        h.onEachTick(() -> player.teleportTo(c.getX() - 3, c.getY(), c.getZ()));
        return order(h, c);
    }
}
