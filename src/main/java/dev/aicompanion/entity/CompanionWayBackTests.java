package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionWorkCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

    /** By a frame of the End «веди к порталу» is not this walk; outside the Nether «выведи из незера» is not. */
    @GameTest(template = "empty")
    public static void theWayBackIsNotHeardWhereItIsNotMeant(GameTestHelper h) {
        var frame = CompanionWorkCommands.endFrameNear;
        var outside = CompanionWorkCommands.outsideNether;
        try {
            CompanionWorkCommands.endFrameNear = () -> true;
            CompanionWorkCommands.outsideNether = () -> true;
            for (String said : new String[]{"веди к порталу", "выведи из незера"}) {
                String routed = CompanionLocalCommands.route(said, "Олег");
                h.assertTrue(routed == null || !routed.contains("walk_heading"), "«" + said + "» routed as " + routed);
            }
        } finally {
            CompanionWorkCommands.endFrameNear = frame;
            CompanionWorkCommands.outsideNether = outside;
        }
        h.succeed();
    }

    /** A home named in the Overworld and a chest of the player's in the Nether: «пошли домой» is still the way to the portal. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 200, batch = "way_back_home")
    public static void aChestInTheNetherIsNoWayHome(GameTestHelper h) {
        CompanionEntity c = arena(h);
        c.places.nameHome(c.blockPosition());
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        CompanionEntity over = AICompanionMod.COMPANION.get().create(nether);
        over.readAdditionalSaveData(saved);
        over.moveTo(5000, 60, 5000);
        CompanionPlayerBuilds.get(nether.getServer()).record(c.getOwnerId(), nether, new BlockPos(5000, 60, 5000), Blocks.CHEST.defaultBlockState());
        var answer = CompanionSites.goToPlace(over, "дом");
        over.discard();
        h.assertTrue(answer.message().contains("горящий портал"), "Said: " + answer.message());
        h.succeed();
    }

    /** The portal high over him: no way up, and the answer says how high and where it is. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000, batch = "way_back_high")
    public static void aPortalOutOfReachIsNamedWithItsHeight(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = portal(h, 60, LINE, 25);
        c.rememberObserved(portal);
        long id = lead(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("выше на 25") && result.message().contains(portal.toShortString()), result.message());
        });
    }

    /** The portal on a shelf high over a sea of lava, no way up on foot: up a column by the shore and over by a bridge, as a player goes. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 4000, batch = "way_back_climb")
    public static void heClimbsToAPortalOverALavaSea(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = shelf(h, 14);
        for (int x = 48; x <= 68; x++) for (int z = LINE - 10; z <= LINE + 10; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.LAVA);
        c.rememberObserved(portal);
        give(c, 128);
        cameTo(h, c, lead(h, c), portal);
    }

    /** The shelf's own rock comes down to the floor: steps are cut up it with a pickaxe, and no block is needed for that. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 6000, batch = "way_back_steps")
    public static void heCutsStepsUpToAPortalOnARock(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = shelf(h, 12);
        for (int x = 50; x <= 66; x++) for (int z = LINE - 8; z <= LINE + 9; z++) for (int y = 2; y <= 12; y++) h.setBlock(new BlockPos(x, y, z), Blocks.NETHERRACK);
        for (int x = 50; x <= 66; x++) for (int z = LINE - 8; z <= LINE + 9; z++) if (h.getBlockState(new BlockPos(x, 13, z)).isAir()) h.setBlock(new BlockPos(x, 13, z), Blocks.NETHERRACK);
        c.rememberObserved(portal);
        give(c, 0);
        cameTo(h, c, lead(h, c), portal);
    }

    /** Under the shelf already, thirty-six blocks below the portal, as in game 31.12. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 6000, batch = "way_back_under")
    public static void fromRightUnderThePortalHeComesUpToIt(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = shelf(h, 36);
        c.moveTo(portal.getX() + .5, h.absolutePos(new BlockPos(0, 2, 0)).getY(), portal.getZ() + .5);
        c.rememberObserved(portal);
        give(c, 128);
        cameTo(h, c, lead(h, c), portal);
    }

    /** A pickaxe and five blocks under a shelf twenty up in the open: told as it is, in good time, and not from the top of a column that ends in the air. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 4000, batch = "way_back_few")
    public static void withTooFewBlocksHeSaysSoAndStaysDown(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = shelf(h, 20);
        c.moveTo(portal.getX() - 12, h.absolutePos(new BlockPos(0, 2, 0)).getY(), portal.getZ() + .5);
        c.rememberObserved(portal);
        give(c, 5);
        long id = lead(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("выше на") && result.message().contains(portal.toShortString()), result.message());
            h.assertTrue(h.relativePos(c.blockPosition()).getY() <= 3, "Up on a column: " + h.relativePos(c.blockPosition()).toShortString());
            System.out.println("WAY_BACK_CLIMB refused tick=" + h.getTick());
        });
    }

    /** «Стоп» in the middle of the climb: no block more, and he stays where it left him. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000, batch = "way_back_climb_stop")
    public static void toldToStopHeClimbsNoFurther(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = shelf(h, 20);
        c.moveTo(portal.getX() - 12, h.absolutePos(new BlockPos(0, 2, 0)).getY(), portal.getZ() + .5);
        c.rememberObserved(portal);
        give(c, 128);
        lead(h, c);
        long[] stopped = {0};
        int[] left = {0};
        h.onEachTick(() -> {
            if (stopped[0] == 0 && c.recovery.active() && h.relativePos(c.blockPosition()).getY() >= 6) {
                h.assertTrue(CompanionEvents.executeAction(owner(h, c), "stop", "", 1).success(), "Not stopped");
                stopped[0] = h.getTick(); left[0] = CompanionLava.plugsCarried(c);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] != 0 && h.getTick() > stopped[0] + 300, "Not stopped long enough yet: " + c.getLastTaskResult());
            h.assertTrue(!c.isWorking() && !c.recovery.active() && c.movementIntent == null, "Still at it: " + c.getLastTaskResult());
            h.assertTrue(CompanionLava.plugsCarried(c) >= left[0] && h.relativePos(c.blockPosition()).getY() <= 8, "Went on up: " + h.relativePos(c.blockPosition()).toShortString());
        });
    }

    /** «Стоп» four blocks short of the portal's height, then the order again: from the top of his own column he goes on up. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 6000, batch = "way_back_again")
    public static void stoppedHighOnHisColumnHeGoesOnWhenLedAgain(GameTestHelper h) { again(h, false, false); }

    /** The same with the world loaded anew in between. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 6000, batch = "way_back_again_loaded")
    public static void stoppedHighAndLoadedAnewHeGoesOn(GameTestHelper h) { again(h, false, true); }

    /** The same on the steps he has cut up a rock. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000, batch = "way_back_again_steps")
    public static void stoppedHighOnHisStepsHeGoesOnWhenLedAgain(GameTestHelper h) { again(h, true, false); }

    private static void again(GameTestHelper h, boolean rock, boolean loaded) {
        int up = rock ? 12 : 20;
        CompanionEntity first = arena(h);
        BlockPos portal = shelf(h, up);
        if (rock) for (int x = 50; x <= 66; x++) for (int z = LINE - 8; z <= LINE + 9; z++) for (int y = 2; y <= 13; y++)
            if (y < 13 || h.getBlockState(new BlockPos(x, y, z)).isAir()) h.setBlock(new BlockPos(x, y, z), Blocks.NETHERRACK);
        first.moveTo(portal.getX() - 12, h.absolutePos(new BlockPos(0, 2, 0)).getY(), portal.getZ() + .5);
        first.rememberObserved(portal);
        give(first, rock ? 0 : 128);
        CompanionEntity[] c = {first};
        var player = owner(h, first);
        h.onEachTick(() -> player.teleportTo(c[0].getX() - 3, c[0].getY(), c[0].getZ()));
        long[] id = {order(h, first)}, stopped = {0};
        boolean[] ordered = {false};
        h.onEachTick(() -> {
            if (stopped[0] == 0 && c[0].onGround() && portal.getY() - c[0].getY() <= 4) {
                h.assertTrue(CompanionEvents.executeAction(player, "stop", "", 1).success(), "Not stopped");
                stopped[0] = h.getTick();
            }
            if (loaded && stopped[0] != 0 && h.getTick() == stopped[0] + 30) {
                CompoundTag saved = new CompoundTag();
                c[0].saveWithoutId(saved);
                c[0].discard();
                c[0] = AICompanionMod.COMPANION.get().create(h.getLevel());
                c[0].load(saved);
                h.assertTrue(h.getLevel().addFreshEntity(c[0]), "Not loaded");
            }
            if (!ordered[0] && stopped[0] != 0 && h.getTick() == stopped[0] + 60) {
                double left = portal.getY() - c[0].getY();
                h.assertTrue(left >= 2 && left < 6, "The scene: he is " + left + " below it");
                ordered[0] = true; id[0] = order(h, c[0]);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(ordered[0], "Not ordered again yet: " + c[0].getLastTaskResult());
            CompanionActionResult result = finished(h, c[0], id[0]);
            h.assertTrue(result.success() && result.message().equals(CompanionPortalBuild.LED), result.message());
            h.assertTrue(Math.abs(c[0].getY() - portal.getY()) <= 2, "Not at its height: " + h.relativePos(c[0].blockPosition()).toShortString());
            System.out.println("WAY_BACK_AGAIN rock=" + rock + " loaded=" + loaded + " tick=" + h.getTick() + " health=" + c[0].getHealth());
        });
    }

    /** The player left behind: he does not go up without them; once they are by him, he does. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 4000, batch = "way_back_climb_lag")
    public static void heWaitsForThePlayerBeforeTheClimb(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = shelf(h, 14);
        c.moveTo(portal.getX() - 14, h.absolutePos(new BlockPos(0, 2, 0)).getY(), portal.getZ() + .5);
        c.rememberObserved(portal);
        give(c, 128);
        var player = owner(h, c);
        long id = order(h, c);
        h.onEachTick(() -> {
            if (h.getTick() >= 600) player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            else h.assertTrue(h.relativePos(c.blockPosition()).getY() <= 3, "Up without the player at tick " + h.getTick());
        });
        cameTo(h, c, id, portal);
    }

    /** A shelf of netherrack with the portal on it, its floor this much over the arena's. */
    private static BlockPos shelf(GameTestHelper h, int up) {
        for (int x = 57; x <= 63; x++) for (int z = LINE - 4; z <= LINE + 5; z++) h.setBlock(new BlockPos(x, 1 + up, z), Blocks.NETHERRACK);
        return portal(h, 60, LINE, up);
    }

    private static void give(CompanionEntity c, int blocks) {
        c.storeInCompanionInventory(new ItemStack(Items.IRON_PICKAXE));
        for (int left = blocks; left > 0; left -= 64) c.storeInCompanionInventory(new ItemStack(Items.NETHERRACK, Math.min(64, left)));
    }

    private static void cameTo(GameTestHelper h, CompanionEntity c, long id, BlockPos portal) {
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.success() && result.message().equals(CompanionPortalBuild.LED), result.message());
            h.assertTrue(Math.abs(c.getY() - portal.getY()) <= 2, "Not at its height: " + h.relativePos(c.blockPosition()).toShortString());
            System.out.println("WAY_BACK_CLIMB tick=" + h.getTick() + " health=" + c.getHealth());
        });
    }

    /** The player stays behind on the way: he waits, then says where the portal is. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400, batch = "way_back_lag")
    public static void leftBehindHeSaysWhereThePortalIs(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = portal(h, 100, LINE);
        c.rememberObserved(portal);
        long id = order(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("Ты отстал") && result.message().contains(portal.toShortString()), result.message());
        });
    }

    /** Near the portal he waits too: «Пришли» is not said with the player still far behind. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1200, batch = "way_back_lag_near")
    public static void byThePortalHeStillWaitsForThePlayer(GameTestHelper h) {
        CompanionEntity c = arena(h);
        BlockPos portal = portal(h, 54, LINE);
        c.rememberObserved(portal);
        long id = order(h, c);
        var player = owner(h, c);
        h.runAfterDelay(300, () -> {
            h.assertTrue(c.isWorking() && c.activeWorkId() == id, "Not waiting: " + c.getLastTaskResult());
            h.assertTrue(c.distanceTo(player) <= CompanionCourse.LAG + 2, "Walked off: " + c.distanceTo(player));
            player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 300, "The player has not caught up yet");
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.success() && result.message().equals(CompanionPortalBuild.LED), result.message());
        });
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
    private static BlockPos portal(GameTestHelper h, int x, int z) { return portal(h, x, z, 0); }

    private static BlockPos portal(GameTestHelper h, int x, int z, int up) {
        for (int dz = -1; dz <= 2; dz++) for (int y = 1; y <= 5; y++)
            if (dz == -1 || dz == 2 || y == 1 || y == 5) h.setBlock(new BlockPos(x, y + up, z + dz), Blocks.OBSIDIAN);
        var lit = Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.Z);
        for (int dz = 0; dz <= 1; dz++) for (int y = 2; y <= 4; y++) h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y + up, z + dz)), lit, 18);
        return h.absolutePos(new BlockPos(x, 2 + up, z));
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
