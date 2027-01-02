package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDragonArrows;
import dev.aicompanion.entity.CompanionEndCrystals;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Issue 388: a crystal no arrow of his is for is broken by a blow from two under it, the pillar between him and the blast. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCrystalBlowTests {
    private static final int GROUND = 0, TOP = 12, X = 16, Z = 24, BLOCKS = 40;

    private CompanionCrystalBlowTests() { }

    /** One dragon and one crystal at a time, as in CompanionEndCrystalTests. */
    static void clean(ServerLevel level) {
        CompanionFixtureCleanup.afterAtomicTests(level);
        for (EnderDragon dragon : level.getDragons()) dragon.discard();
        java.util.List<EndCrystal> crystals = new java.util.ArrayList<>();
        for (var entity : level.getAllEntities()) if (entity instanceof EndCrystal crystal) crystals.add(crystal);
        crystals.forEach(EndCrystal::discard);
    }
    @AfterBatch(batch = "crystal_blow_hungry_wounded") public static void afterHungryWounded(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_raw_wounded") public static void afterRawWounded(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_bread_wounded") public static void afterBreadWounded(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_told_wounded") public static void afterToldWounded(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_bitten_wounded") public static void afterBittenWounded(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_bare") public static void afterBare(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_changed") public static void afterChanged(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_obsidian") public static void afterObsidian(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_fence") public static void afterFence(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_next") public static void afterNext(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_wide") public static void afterWide(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_too_wide") public static void afterTooWide(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_few") public static void afterFew(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_stop") public static void afterStop(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_bow") public static void afterBow(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_three") public static void afterThree(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_tall") public static void afterTall(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_high") public static void afterHigh(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_top") public static void afterTop(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_dragon") public static void afterDragon(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_wait") public static void afterWait(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_guard") public static void afterGuard(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_off") public static void afterOff(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_no_way") public static void afterNoWay(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_cage") public static void afterCage(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_hurt") public static void afterHurt(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_forty") public static void afterForty(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_thrown") public static void afterThrown(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_widest") public static void afterWidest(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_bars") public static void afterBars(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_bars_off") public static void afterBarsOff(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_later") public static void afterLater(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_penned") public static void afterPenned(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_worn_out") public static void afterWornOut(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_short") public static void afterShort(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_resume") public static void afterResume(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_caged_bare") public static void afterCagedBare(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_caged_wounded") public static void afterCagedWounded(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_full") public static void afterFull(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_walking") public static void afterWalking(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_again") public static void afterAgain(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blow_dig_stop") public static void afterDigStop(ServerLevel level) { clean(level); }

    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_bare")
    public static void withNoBowHeBreaksItFromUnderAndLives(GameTestHelper h) { broken(h, 2, fighter(h, BLOCKS, false), tower(h, 2)); }

    /** The last crystal gone and no bow: he says what is next, not to stand about in silence far from the portal (live, 31.12). */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_next")
    public static void withTheLastOneGoneHeCallsThePlayerToThePortal(GameTestHelper h) {
        CompanionEntity c = fighter(h, BLOCKS, false);
        CompanionDragonArrows.setOn(c, true);
        EndCrystal crystal = tower(h, 2);
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && CompanionEndCrystals.said(c).stream().filter(line -> line.contains("Пойдём к порталу") && line.contains("Дашь лук")).count() == 1,
                "Silent about the dragon: " + CompanionEndCrystals.said(c)));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_three")
    public static void atAPillarOfRadiusThreeHeBreaksIt(GameTestHelper h) { broken(h, 3, fighter(h, BLOCKS, false), tower(h, 3)); }

    /** The End's stone in the bag is a block for this column, and for no other of his. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_tall")
    public static void inDiamondsHeGoesHigherOnTheEndsStone(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2, 18);
        CompanionEntity c = fighter(h, 0, false);
        armour(c);
        c.setItem(0, new ItemStack(Items.END_STONE, BLOCKS));
        h.assertTrue(c.temporaryPillar().soilCarried() == 0, "The End's stone counts for every column");
        broken(h, 2, c, crystal, Items.END_STONE);
    }

    /** The height of the End's tallest towers over the island: with a water bucket for the fall he goes up them too. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000, batch = "crystal_blow_forty")
    public static void withAWaterBucketHeGoesFortyUp(GameTestHelper h) {
        EndCrystal crystal = tower(h, 4, 40);
        CompanionEntity c = fighter(h, 64, false);
        c.setItem(5, new ItemStack(Items.WATER_BUCKET));
        broken(h, 4, c, crystal);
    }

    /** Thrown off near the top as a dragon's wings throw: down into his own water, up again, and the crystal is broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 5000, batch = "crystal_blow_thrown")
    public static void thrownOffAHighColumnHeLandsInHisWaterAndGoesAgain(GameTestHelper h) {
        EndCrystal crystal = tower(h, 3, 40);
        CompanionEntity c = fighter(h, 64, false);
        c.setItem(4, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(5, new ItemStack(Items.WATER_BUCKET));
        double floor = c.getY();
        int[] thrown = {0};
        h.onEachTick(() -> {
            if (thrown[0] == 0 && c.getY() > floor + 34) { thrown[0] = 1; c.push(0, .2, -.6); }
            else if (thrown[0] == 1 && c.getY() < floor + 1) thrown[0] = 2;
        });
        h.succeedWhen(() -> h.assertTrue(thrown[0] == 2 && crystal.isRemoved() && c.isAlive() && c.getHealth() > c.getMaxHealth() - 3 && count(c, Items.WATER_BUCKET) == 1,
                "Thrown " + thrown[0] + ", health " + c.getHealth() + ", " + CompanionEndCrystals.state(c) + CompanionEndCrystals.said(c)));
    }

    /** The widest tower: no cell beside it is within a blow, so he digs into its edge from the top of his column, and comes back onto it to go down. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000, batch = "crystal_blow_widest")
    public static void atTheWidestTowerHeDigsIntoItsEdge(GameTestHelper h) {
        EndCrystal crystal = tower(h, 5);
        CompanionEntity c = fighter(h, BLOCKS, false);
        c.setItem(2, new ItemStack(Items.DIAMOND_PICKAXE));
        broken(h, 5, c, crystal);
    }

    /** While he climbs, a player puts a stone of theirs in the edge he meant to dig: it stays, and he breaks the crystal from another side (review #842). */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = "crystal_blow_changed")
    public static void aPlayersBlockSetInTheEdgeMeanwhileStays(GameTestHelper h) { theirsStays(h, Blocks.STONE); }

    /** Their obsidian looks as the tower's: told from it by the record of what players set down. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = "crystal_blow_obsidian")
    public static void aPlayersObsidianSetInTheEdgeMeanwhileStays(GameTestHelper h) { theirsStays(h, Blocks.OBSIDIAN); }

    private static void theirsStays(GameTestHelper h, net.minecraft.world.level.block.Block block) {
        EndCrystal crystal = tower(h, 5);
        CompanionEntity c = fighter(h, BLOCKS, false);
        c.setItem(2, new ItemStack(Items.DIAMOND_PICKAXE));
        BlockPos[] theirs = {null};
        double floor = c.getY();
        h.onEachTick(() -> {
            if (theirs[0] != null) { h.assertTrue(h.getLevel().getBlockState(theirs[0]).is(block), "The player's block is gone"); return; }
            if (c.getY() < floor + 2) return;
            // The edge's cell beside his column, at the height he will stand at.
            BlockPos top = new BlockPos(c.getBlockX(), (int) Math.round(crystal.getY()) - 2, c.getBlockZ());
            for (var way : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos at = top.relative(way);
                if (!h.getLevel().getBlockState(at).is(Blocks.OBSIDIAN)) continue;
                h.getLevel().setBlockAndUpdate(at, block.defaultBlockState());
                dev.aicompanion.entity.CompanionPlayerBuilds.get(h.getLevel().getServer()).record(c.getOwnerId(), h.getLevel(), at, block.defaultBlockState());
                theirs[0] = at;
            }
        });
        h.succeedWhen(() -> h.assertTrue(theirs[0] != null && crystal.isRemoved() && c.isAlive() && c.onGround() && c.getY() < floor + .5,
                "Theirs " + theirs[0] + ", " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c)));
    }

    /** A player's fence of iron bars on an open tower is no cage: it stays, and he strikes from another side (review #842). */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = "crystal_blow_fence")
    public static void aPlayersFenceOnTheTowerStays(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        java.util.List<BlockPos> fence = new java.util.ArrayList<>();
        double floor = c.getY();
        h.onEachTick(() -> {
            if (!crystal.isAlive()) return;
            for (BlockPos bar : fence) h.assertTrue(h.getLevel().getBlockState(bar).is(Blocks.IRON_BARS), "The player's fence is broken at " + bar);
            if (!fence.isEmpty() || c.getY() < floor + 4) return;
            var way = net.minecraft.core.Direction.getNearest(c.getX() - crystal.getX(), 0, c.getZ() - crystal.getZ());
            for (int along = -2; along <= 2; along++) {
                BlockPos bar = crystal.blockPosition().below().relative(way, 2).relative(way.getClockWise(), along);
                h.getLevel().setBlockAndUpdate(bar, Blocks.IRON_BARS.defaultBlockState());
                dev.aicompanion.entity.CompanionPlayerBuilds.get(h.getLevel().getServer()).record(c.getOwnerId(), h.getLevel(), bar, Blocks.IRON_BARS.defaultBlockState());
                fence.add(bar);
            }
        });
        h.succeedWhen(() -> h.assertTrue(!fence.isEmpty() && crystal.isRemoved() && c.isAlive() && c.onGround() && c.getY() < floor + .5,
                CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c)));
    }

    /** No bow and a cage: the one bar his blow goes through comes out, and he strikes. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_bars")
    public static void withNoBowHeBreaksTheCagedOneToo(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        cage(h);
        broken(h, 2, fighter(h, BLOCKS, false), crystal);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "crystal_blow_bars_off")
    public static void withCagesSwitchedOffHeLeavesItAndSaysSo(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        cage(h);
        CompanionEntity c = fighter(h, BLOCKS, false);
        dev.aicompanion.entity.CompanionCrystalCage.setOn(c, false);
        h.runAtTickTime(300, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && count(c, Items.COBBLESTONE) == BLOCKS
                // Once, in the one line; how many depends on what else stands near.
                && CompanionEndCrystals.said(c).size() == 1 && CompanionEndCrystals.said(c).getFirst().endsWith("только ты: залезть и разбить."), "Said " + CompanionEndCrystals.said(c))));
    }

    /** With nothing to break the fall, a column of thirty: no armour makes the fall off it one to live through, so it is not raised. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "crystal_blow_high")
    public static void aColumnThatWouldKillHimIsNotRaised(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2, 31);
        CompanionEntity c = fighter(h, BLOCKS, false);
        armour(c);
        double floor = c.getY();
        h.runAtTickTime(300, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && count(c, Items.COBBLESTONE) == BLOCKS && c.getY() < floor + .5
                && CompanionEndCrystals.said(c).equals(java.util.List.of("Нечем сбивать кристаллы: нужны лук и стрелы.", "А дашь ведро воды — залезу и на высокие: сорвусь, так на воду.")), "Said " + CompanionEndCrystals.said(c))));
    }

    /** The player comes under the crystal as he climbs: he waits at the top, and «стоп» brings him down from there. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_top")
    public static void toldToStopAtTheTopHeComesDown(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        double floor = c.getY(), top = crystal.getY() - 2;
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        int[] waited = {0};
        h.onEachTick(() -> {
            if (c.getY() > floor + 3 && waited[0] == 0) { Vec3 near = h.absoluteVec(new Vec3(X + .5, GROUND + 1, Z - 6.5)); owner.teleportTo(near.x, near.y, near.z); }
            if (c.onGround() && Math.abs(c.getY() - top) < .1 && waited[0] < 61 && ++waited[0] == 60) CompanionEvents.executeAction(owner, "stop", "", 1);
        });
        h.succeedWhen(() -> h.assertTrue(waited[0] >= 60 && crystal.isAlive() && c.onGround() && c.getY() < floor + .5 && count(c, Items.COBBLESTONE) == BLOCKS
                && c.getHealth() == c.getMaxHealth(), "Waited " + waited[0] + " at the top, now " + (c.getY() - floor) + " up, " + count(c, Items.COBBLESTONE) + " " + CompanionEndCrystals.state(c)));
    }

    /** The dragon comes near mid-climb: down he comes, and goes up again once it is away. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_dragon")
    public static void withTheDragonNearHeComesDownAndGoesAgainLater(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        double floor = c.getY();
        Vec3 near = h.absoluteVec(new Vec3(X + .5, TOP + 20, Z + .5)), far = h.absoluteVec(new Vec3(16.5, TOP + 70, 16.5));
        int[] phase = {0};
        h.onEachTick(() -> {
            EnderDragon dragon = h.getLevel().getDragons().stream().filter(one -> one.distanceToSqr(crystal) < 100 * 100).findFirst().orElse(null);
            if (phase[0] == 0 && c.getY() > floor + 5) { phase[0] = 1; dragon.moveTo(near.x, near.y, near.z); }
            else if (phase[0] == 1 && c.onGround() && c.getY() < floor + .5 && !c.temporaryPillar().isActive()) { phase[0] = 2; dragon.moveTo(far.x, far.y, far.z); }
        });
        h.succeedWhen(() -> h.assertTrue(phase[0] == 2 && crystal.isRemoved() && c.getHealth() >= c.getMaxHealth() - 1
                && CompanionEndCrystals.said(c).contains("Дракон рядом — слезаю, пережду."), "Phase " + phase[0] + " " + CompanionEndCrystals.state(c) + CompanionEndCrystals.said(c)));
    }

    /** The dragon by the tower all along, no bucket: after a minute he says once that he is still at it, and not that he has given it up. */
    @GameTest(template = "tall_tree", timeoutTicks = 2000, batch = "crystal_blow_later")
    public static void keptOffForLongHeSaysHeIsStillAtIt(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        Vec3 near = h.absoluteVec(new Vec3(X + .5, TOP + 20, Z + .5)), over = h.absoluteVec(new Vec3(16.5, TOP + 70, 16.5));
        for (EnderDragon dragon : h.getLevel().getDragons()) if (dragon.distanceToSqr(over) < 1) dragon.moveTo(near.x, near.y, near.z);
        CompanionEntity c = fighter(h, BLOCKS, false);
        h.runAtTickTime(1100, () -> h.assertTrue(CompanionEndCrystals.said(c).isEmpty(), "Said early " + CompanionEndCrystals.said(c)));
        h.runAtTickTime(1900, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && count(c, Items.COBBLESTONE) == BLOCKS && CompanionEndCrystals.said(c).size() == 1
                && CompanionEndCrystals.said(c).getFirst().startsWith("К остальным кристаллам пока не подобраться"), "Said " + CompanionEndCrystals.said(c))));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_blow_wait")
    public static void toldToWaitOnTheWayToTheTowerHeStays(GameTestHelper h) { orderedOff(h, "wait"); }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_blow_guard")
    public static void toldToGuardOnTheWayToTheTowerHeStays(GameTestHelper h) { orderedOff(h, "protect"); }

    /** «Жди», «охраняй» before the first block: no column after it, nothing of his spent. */
    private static void orderedOff(GameTestHelper h, String order) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        double floor = c.getY();
        long[] told = {0};
        double[] highest = {floor};
        h.onEachTick(() -> {
            if (told[0] > 0) highest[0] = Math.max(highest[0], c.getY());
            else if (CompanionEndCrystals.said(c).stream().anyMatch(line -> line.contains("залезу рядом"))) {
                told[0] = h.getTick();
                CompanionEvents.executeAction((net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()), order, "", 1);
            }
        });
        h.succeedWhen(() -> h.assertTrue(told[0] > 0 && h.getTick() > told[0] + 400 && highest[0] < floor + 1.5 && crystal.isAlive() && count(c, Items.COBBLESTONE) == BLOCKS,
                "Went on after «" + order + "»: " + (highest[0] - floor) + " " + CompanionEndCrystals.state(c)));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "crystal_blow_off")
    public static void switchedOffMidClimbHeComesDown(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        double floor = c.getY();
        long[] off = {0};
        h.onEachTick(() -> {
            if (off[0] == 0 && c.getY() > floor + 5) { off[0] = h.getTick(); CompanionEndCrystals.setByHand(c, false); }
        });
        h.succeedWhen(() -> h.assertTrue(off[0] > 0 && h.getTick() > off[0] + 200 && crystal.isAlive() && c.onGround() && c.getY() < floor + .5 && count(c, Items.COBBLESTONE) == BLOCKS,
                "Went on with it off: " + (c.getY() - floor) + " " + CompanionEndCrystals.state(c)));
    }

    /** Penned away from the tower: no way to the column's foot is no try, and one word of it; once out, he breaks it. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_no_way")
    public static void withNoWayToTheFootTheCrystalIsNotSpent(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        pen(h, Blocks.OBSIDIAN);
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        h.runAtTickTime(300, () -> {
            h.assertTrue(crystal.isAlive() && count(c, Items.COBBLESTONE) == BLOCKS, "Built in the pen: " + CompanionEndCrystals.state(c));
            pen(h, Blocks.AIR);
            Vec3 beside = h.absoluteVec(new Vec3(2.5, GROUND + 1, 30.5));
            owner.teleportTo(beside.x, beside.y, beside.z);
        });
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && CompanionEndCrystals.said(c).stream().filter(line -> line.contains("залезу рядом")).count() == 1,
                "Spent, or said again: " + CompanionEndCrystals.state(c) + CompanionEndCrystals.said(c)));
    }

    private static void pen(GameTestHelper h, net.minecraft.world.level.block.Block block) {
        for (int k = -5; k <= 5; k++) for (int l = -5; l <= 5; l++)
            if (Math.abs(k) == 5 || Math.abs(l) == 5) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(X + k, GROUND + y, 8 + l), block);
    }

    /** A cage he has opened still has its other bars: with the arrows gone he breaks the one in his way, and does not strike through it. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_cage")
    public static void withTheArrowsGoneAnOpenedCageIsBrokenByHand(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        cage(h);
        CompanionEntity c = fighter(h, BLOCKS, true);
        armour(c);
        long[] opened = {0};
        h.onEachTick(() -> {
            if (opened[0] == 0 && CompanionEndCrystals.said(c).contains("Решётку выломал. Спущусь и собью.")) { opened[0] = h.getTick(); c.setItem(4, ItemStack.EMPTY); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(opened[0] > 0, "The cage is shut: " + CompanionEndCrystals.state(c));
            h.assertTrue(crystal.isRemoved() && c.isAlive() && c.getHealth() >= c.getMaxHealth() - 1, "The crystal stands: " + CompanionEndCrystals.state(c) + CompanionEndCrystals.said(c));
        });
    }

    /** The bars of the game's guarded pillars (SpikeFeature), as in CompanionCrystalCageTests. */
    private static void cage(GameTestHelper h) {
        for (int k = -2; k <= 2; k++) for (int l = -2; l <= 2; l++) for (int up = 0; up <= 3; up++) {
            boolean roof = up == 3, alongZ = Math.abs(k) == 2 || roof, alongX = Math.abs(l) == 2 || roof;
            if (alongZ || alongX) h.setBlock(new BlockPos(X + k, TOP + 1 + up, Z + l), Blocks.IRON_BARS.defaultBlockState().setValue(IronBarsBlock.NORTH, alongZ && l != -2)
                    .setValue(IronBarsBlock.SOUTH, alongZ && l != 2).setValue(IronBarsBlock.WEST, alongX && k != -2).setValue(IronBarsBlock.EAST, alongX && k != 2));
        }
        h.setBlock(new BlockPos(X, TOP + 1, Z), Blocks.BEDROCK);
    }

    /** Hurt on the way up past what the column allows: down, and up again once he is better, with no try spent. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_hurt")
    public static void woundedMidClimbHeComesDownAndGoesAgain(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        double floor = c.getY();
        int[] phase = {0};
        h.onEachTick(() -> {
            if (phase[0] == 0 && c.getY() > floor + 5) { phase[0] = 1; c.setHealth(8); }
            else if (phase[0] == 1 && crystal.isAlive() && c.onGround() && c.getY() < floor + .5 && !c.temporaryPillar().isActive()) { phase[0] = 2; c.setHealth(c.getMaxHealth()); }
        });
        h.succeedWhen(() -> h.assertTrue(phase[0] == 2 && crystal.isRemoved(), "Phase " + phase[0] + " " + CompanionEndCrystals.state(c) + CompanionEndCrystals.said(c)));
    }

    /** The widest pillar a blow gets past: only its corner cell is out of the pillar and within reach. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_wide")
    public static void atAWidePillarHeTakesTheCorner(GameTestHelper h) { broken(h, 4, fighter(h, BLOCKS, false), tower(h, 4)); }

    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "crystal_blow_too_wide")
    public static void atAPillarTooWideItStaysThePlayers(GameTestHelper h) {
        EndCrystal crystal = tower(h, 5);
        CompanionEntity c = fighter(h, BLOCKS, false);
        h.runAtTickTime(300, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && count(c, Items.COBBLESTONE) == BLOCKS
                && CompanionEndCrystals.said(c).equals(java.util.List.of("Нечем сбивать кристаллы: нужны лук и стрелы.", "А дашь алмазную кирку — врежусь в край широкой башни и разобью вплотную.")), "Said " + CompanionEndCrystals.said(c))));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "crystal_blow_few")
    public static void withTooFewBlocksHeDoesNotStart(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, 5, false);
        double floor = c.getY();
        h.runAtTickTime(300, () -> h.succeedIf(() -> {
            h.assertTrue(crystal.isAlive() && count(c, Items.COBBLESTONE) == 5 && c.getY() < floor + .5, "Started: " + CompanionEndCrystals.state(c));
            h.assertTrue(CompanionEndCrystals.said(c).stream().anyMatch(line -> line.matches("А дашь ещё блоки на столб: \\d+ \\(камень Края сойдёт\\) — разобью вплотную\\.")),
                    "Said " + CompanionEndCrystals.said(c));
        }));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "crystal_blow_stop")
    public static void toldToStopOnTheWayUpHeComesDown(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        double floor = c.getY();
        int[] stopped = {0};
        h.onEachTick(() -> {
            if (stopped[0] > 0 || c.getY() < floor + 5) return;
            stopped[0] = c.tickCount;
            CompanionEvents.executeAction((net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()), "stop", "", 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] > 0, "He never climbed; " + CompanionEndCrystals.state(c));
            h.assertTrue(c.tickCount > stopped[0] + 100 && c.onGround() && c.getY() < floor + .5 && count(c, Items.COBBLESTONE) == BLOCKS,
                    "Still up, or the column left: " + c.getY() + ", " + count(c, Items.COBBLESTONE));
            h.assertTrue(crystal.isAlive() && c.getHealth() == c.getMaxHealth(), "The crystal is gone, or he fell: " + c.getHealth());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_blow_bow")
    public static void withABowHeShootsAndDoesNotClimb(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, true);
        double floor = c.getY();
        double[] highest = {floor};
        h.onEachTick(() -> highest[0] = Math.max(highest[0], c.getY()));
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && highest[0] < floor + 2 && count(c, Items.COBBLESTONE) == BLOCKS,
                "Not shot, or he climbed " + (highest[0] - floor) + ": " + CompanionEndCrystals.state(c) + CompanionEndCrystals.said(c)));
    }

    /** Armed, but walled in under the pillar: every stand out of the blast is past the wall, so it is the blow. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_penned")
    public static void withNoStandOutOfTheBlastHeBreaksItByHand(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        for (int k = -5; k <= 5; k++) for (int l = -5; l <= 5; l++)
            if (Math.abs(k) == 5 || Math.abs(l) == 5) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(X + k, GROUND + y, Z + l), Blocks.OBSIDIAN);
        CompanionEntity c = fighter(h, BLOCKS, true);
        Vec3 in = h.absoluteVec(new Vec3(X + .5, GROUND + 1, Z - 3.5));
        c.teleportTo(in.x, in.y, in.z);
        broken(h, 2, c, crystal);
    }

    /** His pickaxe wore out on the last column (game 02.01, five minutes of walking after the player): a new one of the wood and stone he carries. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_worn_out")
    public static void withHisPickaxeWornOutHeMakesOneAndClimbs(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        c.setItem(2, new ItemStack(Items.BIRCH_LOG, 7));
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && c.isAlive() && count(c, Items.STONE_PICKAXE) == 1,
                "No climb: " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c)));
    }

    /** Four blocks for a column of ten, on the End's stone: he digs the rest as a player does, and not what is under his own feet. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_short")
    public static void shortOfBlocksHeDigsTheEndsStoneAndClimbs(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        int all = endFloor(h);
        CompanionEntity c = onTheEndsStone(h, 4);
        // The player's torches beside him: the stone under them is not his to take.
        java.util.List<BlockPos> torches = java.util.List.of(new BlockPos(X + 1, GROUND + 2, 8), new BlockPos(X - 1, GROUND + 2, 8),
                new BlockPos(X, GROUND + 2, 9), new BlockPos(X, GROUND + 2, 7));
        torches.forEach(at -> h.setBlock(at, Blocks.TORCH));
        var left = new java.util.HashSet<BlockPos>();
        for (int x = 6; x <= 26; x++) for (int z = 2; z <= 28; z++) if (h.getBlockState(new BlockPos(x, GROUND + 1, z)).is(Blocks.END_STONE)) left.add(new BlockPos(x, GROUND + 1, z));
        String[] under = {""};
        h.onEachTick(() -> left.removeIf(at -> {
            if (h.getBlockState(at).is(Blocks.END_STONE)) return false;
            BlockPos feet = h.relativePos(c.blockPosition());
            if (feet.getX() == at.getX() && feet.getZ() == at.getZ()) under[0] = at.toShortString();
            return true;
        }));
        h.succeedWhen(() -> {
            h.assertTrue(crystal.isRemoved() && c.isAlive(), "No climb: " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c));
            h.assertTrue(under[0].isEmpty(), "Dug from under himself at " + under[0]);
            h.assertTrue(torches.stream().allMatch(at -> h.getBlockState(at).is(Blocks.TORCH)), "A torch knocked off");
            h.assertTrue(all - left.size() >= 6 && all - left.size() <= 14, "Dug " + (all - left.size()));
        });
    }

    /** «Стоп» between two blocks of the digging: no more of them, and no column. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_blow_dig_stop")
    public static void toldToStopWhileDiggingHeStops(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        int all = endFloor(h);
        CompanionEntity c = onTheEndsStone(h, 4);
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        long[] told = {0};
        int[] then = {0};
        h.onEachTick(() -> {
            if (told[0] == 0 && endStone(h) < all) {
                told[0] = h.getTick();
                then[0] = endStone(h);
                CompanionEvents.executeAction(owner, "stop", "", 1);
            }
        });
        h.succeedWhen(() -> h.assertTrue(told[0] > 0 && h.getTick() > told[0] + 300 && crystal.isAlive() && endStone(h) == then[0],
                "Went on digging: " + (then[0] - endStone(h)) + " " + CompanionEndCrystals.state(c)));
    }

    /** A bag with no room for the End's stone: said once, and no block broken for nothing. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "crystal_blow_full")
    public static void withAFullBagHeSaysSoAndDigsNothing(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        int all = endFloor(h);
        CompanionEntity c = onTheEndsStone(h, 4);
        for (int slot = 3; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.SADDLE));
        h.runAtTickTime(400, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && endStone(h) == all
                && CompanionEndCrystals.said(c).stream().filter(line -> line.startsWith("Сумка полна")).count() == 1,
                "Dug " + (all - endStone(h)) + ", said " + CompanionEndCrystals.said(c))));
    }

    /** Between the End's stone and bare rock what he lacks changes with where he stands: each word of it is said once. */
    @GameTest(template = "tall_tree", timeoutTicks = 2200, batch = "crystal_blow_walking")
    public static void walkingOnAndOffTheEndsStoneHeSaysEachLineOnce(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        Vec3 near = h.absoluteVec(new Vec3(X + .5, TOP + 20, Z + .5)), over = h.absoluteVec(new Vec3(16.5, TOP + 70, 16.5));
        for (EnderDragon dragon : h.getLevel().getDragons()) if (dragon.distanceToSqr(over) < 1) dragon.moveTo(near.x, near.y, near.z);
        for (int x = 2; x <= 10; x++) for (int z = 2; z <= 10; z++) h.setBlock(new BlockPos(x, GROUND + 1, z), Blocks.END_STONE);
        CompanionEntity c = fighter(h, 4, false);
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        java.util.function.Consumer<Vec3> go = to -> {
            Vec3 at = h.absoluteVec(to);
            c.teleportTo(at.x, at.y, at.z);
            owner.teleportTo(at.x - 2, at.y, at.z);
        };
        Vec3 stone = new Vec3(6.5, GROUND + 2, 6.5), rock = new Vec3(26.5, GROUND + 1, 8.5);
        go.accept(rock);
        h.runAtTickTime(100, () -> go.accept(stone));
        h.runAtTickTime(1500, () -> go.accept(rock));
        h.runAtTickTime(1600, () -> go.accept(stone));
        h.runAtTickTime(1900, () -> h.succeedIf(() -> {
            var said = CompanionEndCrystals.said(c);
            h.assertTrue(crystal.isAlive() && said.stream().filter(line -> line.startsWith("А дашь ещё блоки")).count() == 1
                    && said.stream().filter(line -> line.startsWith("К остальным кристаллам")).count() == 1, "Said " + said);
        }));
    }

    /** The pickaxe given him wears out too: once a crystal is broken, what he lacks is said anew. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_again")
    public static void withThePickaxeGoneAgainHeAsksAgain(GameTestHelper h) {
        EndCrystal first = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        c.setItem(2, ItemStack.EMPTY);
        double floor = c.getY();
        java.util.function.LongSupplier asked = () -> CompanionEndCrystals.said(c).stream().filter(line -> line.startsWith("А дашь кирку")).count();
        h.runAtTickTime(100, () -> {
            h.assertTrue(asked.getAsLong() == 1, "Not told: " + CompanionEndCrystals.said(c));
            c.setItem(2, new ItemStack(Items.IRON_PICKAXE));
        });
        boolean[] gone = {false};
        h.onEachTick(() -> {
            if (gone[0] || !first.isRemoved() || !c.onGround() || c.getY() > floor + .5 || c.temporaryPillar().isActive()) return;
            gone[0] = true;
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.IRON_PICKAXE)) c.setItem(slot, ItemStack.EMPTY);
            if (c.getMainHandItem().is(Items.IRON_PICKAXE)) c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            EndCrystal second = new EndCrystal(h.getLevel(), first.getX(), first.getY(), first.getZ());
            h.getLevel().addFreshEntity(second);
        });
        h.succeedWhen(() -> h.assertTrue(gone[0] && asked.getAsLong() == 2, "Said " + CompanionEndCrystals.said(c) + "; " + CompanionEndCrystals.state(c)));
    }

    /** Only the caged one left and no pickaxe: what he lacks is said, and to «продолжай»; with wood in the bag he makes one and breaks it. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "crystal_blow_caged_bare")
    public static void withOnlyTheCagedLeftHeAsksForAPickaxeOrMakesIt(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        cage(h);
        CompanionEntity c = fighter(h, BLOCKS, false);
        c.setItem(2, ItemStack.EMPTY);
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        java.util.function.LongSupplier asked = () -> CompanionEndCrystals.said(c).stream().filter(line -> line.startsWith("Кристалл в клетке. А дашь кирку")).count();
        h.runAtTickTime(100, () -> {
            h.assertTrue(asked.getAsLong() == 1, "Not told: " + CompanionEndCrystals.said(c));
            CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1);
        });
        h.runAtTickTime(200, () -> CompanionEvents.executeAction(owner, "goal_resume", "", 1));
        h.runAtTickTime(300, () -> {
            h.assertTrue(asked.getAsLong() == 2 && crystal.isAlive(), "To «продолжай»: " + CompanionEndCrystals.said(c));
            c.setItem(2, new ItemStack(Items.BIRCH_LOG, 7));
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 300 && crystal.isRemoved() && c.isAlive(), CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c)));
    }

    /** Only the caged one left, wounded with nothing to eat: said, as for an open one. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "crystal_blow_caged_wounded")
    public static void woundedWithOnlyTheCagedLeftHeSaysSo(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        cage(h);
        CompanionEntity c = wounded(h);
        h.runAtTickTime(300, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && CompanionEndCrystals.said(c).stream().filter(line -> line.startsWith("Я ранен, а есть нечего")).count() == 1,
                "Said " + CompanionEndCrystals.said(c))));
    }

    /** A layer of the End's stone over the ground round the tower; the count laid. */
    private static int endFloor(GameTestHelper h) {
        for (int x = 6; x <= 26; x++) for (int z = 2; z <= 28; z++) {
            BlockPos at = new BlockPos(x, GROUND + 1, z);
            if (h.getBlockState(at).isAir()) h.setBlock(at, Blocks.END_STONE);
        }
        return endStone(h);
    }

    private static int endStone(GameTestHelper h) {
        int count = 0;
        for (int x = 6; x <= 26; x++) for (int z = 2; z <= 28; z++) if (h.getBlockState(new BlockPos(x, GROUND + 1, z)).is(Blocks.END_STONE)) count++;
        return count;
    }

    private static CompanionEntity onTheEndsStone(GameTestHelper h, int blocks) {
        CompanionEntity c = fighter(h, blocks, false);
        Vec3 on = h.absoluteVec(new Vec3(X + .5, GROUND + 2, 8.5));
        c.teleportTo(on.x, on.y, on.z);
        return c;
    }

    /** No pickaxe and no wood for one: what he lacks is said once, and again to «продолжай». */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_blow_resume")
    public static void toldToGoOnHeSaysAgainWhatHeLacks(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = fighter(h, BLOCKS, false);
        c.setItem(2, ItemStack.EMPTY);
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        java.util.function.LongSupplier asked = () -> CompanionEndCrystals.said(c).stream().filter(line -> line.startsWith("А дашь кирку")).count();
        h.runAtTickTime(100, () -> {
            h.assertTrue(asked.getAsLong() == 1, "Not told once: " + CompanionEndCrystals.said(c));
            CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1);
        });
        h.runAtTickTime(300, () -> {
            h.assertTrue(asked.getAsLong() == 1, "Said again unasked: " + CompanionEndCrystals.said(c));
            CompanionEvents.executeAction(owner, "goal_resume", "", 1);
        });
        h.runAtTickTime(600, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && asked.getAsLong() == 2, "Said " + CompanionEndCrystals.said(c))));
    }

    /** Wounded with nothing to eat (game 02.01, six minutes in silence): said once, to the order too; fed, he climbs by himself. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000, batch = "crystal_blow_hungry_wounded")
    public static void woundedWithNothingToEatHeSaysSoOnceAndClimbsWhenFed(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = wounded(h);
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        String hurt = "Я ранен, а есть нечего";
        h.runAtTickTime(200, () -> {
            h.assertTrue(crystal.isAlive() && count(c, Items.COBBLESTONE) == BLOCKS && CompanionEndCrystals.said(c).stream().filter(line -> line.startsWith(hurt)).count() == 1,
                    "Not told once: " + CompanionEndCrystals.said(c));
            var answer = CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1);
            h.assertTrue(answer.message().contains(hurt), "The order answered " + answer.message());
        });
        h.runAtTickTime(1600, () -> {
            h.assertTrue(crystal.isAlive() && CompanionEndCrystals.said(c).size() == 1, "Said more: " + CompanionEndCrystals.said(c));
            c.setItem(5, new ItemStack(Items.COOKED_BEEF, 3));
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 1600 && crystal.isRemoved() && c.isAlive(), "Fed, no climb: health " + c.getHealth() + ", " + CompanionEndCrystals.state(c)));
    }

    /** Raw chicken and nothing else: he eats it as a player would, and climbs. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000, batch = "crystal_blow_raw_wounded")
    public static void woundedWithOnlyRawChickenHeEatsItAndClimbs(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = wounded(h);
        c.setItem(5, new ItemStack(Items.CHICKEN, 10));
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && c.isAlive() && count(c, Items.CHICKEN) < 10
                && CompanionEndCrystals.said(c).stream().noneMatch(line -> line.contains("ранен")), "Chicken " + count(c, Items.CHICKEN) + ", health " + c.getHealth() + " " + CompanionEndCrystals.said(c)));
    }

    /** With bread enough the raw chicken stays in the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000, batch = "crystal_blow_bread_wounded")
    public static void woundedWithBreadHeLeavesTheRawChicken(GameTestHelper h) {
        EndCrystal crystal = tower(h, 2);
        CompanionEntity c = wounded(h);
        c.setItem(5, new ItemStack(Items.CHICKEN, 10));
        c.setItem(6, new ItemStack(Items.BREAD, 4));
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && count(c, Items.CHICKEN) == 10, "Chicken " + count(c, Items.CHICKEN) + ", health " + c.getHealth()));
    }

    /** «Стой»: no fight waits for him, so no raw meat and no word. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "crystal_blow_told_wounded")
    public static void toldToStopHeDoesNotEatTheRawChicken(GameTestHelper h) {
        tower(h, 2);
        CompanionEntity c = wounded(h);
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        CompanionEvents.executeAction(owner, "stop", "", 1);
        c.setItem(5, new ItemStack(Items.CHICKEN, 10));
        h.runAtTickTime(200, () -> h.succeedIf(() -> h.assertTrue(count(c, Items.CHICKEN) == 10 && CompanionEndCrystals.said(c).isEmpty(),
                "Chicken " + count(c, Items.CHICKEN) + " " + CompanionEndCrystals.said(c))));
    }

    /** A monster after him at his side: no time for raw meat. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "crystal_blow_bitten_wounded")
    public static void withAMonsterAtHisSideHeDoesNotStopForRawChicken(GameTestHelper h) {
        tower(h, 2);
        CompanionEntity c = wounded(h);
        var husk = h.spawn(EntityType.HUSK, X + 2, GROUND + 1, 8);
        husk.setNoAi(true);
        husk.setInvulnerable(true);
        // Kept at his side wherever he backs off to.
        h.onEachTick(() -> { husk.moveTo(c.getX() + 1, c.getY(), c.getZ()); husk.setTarget(c); });
        c.setItem(5, new ItemStack(Items.CHICKEN, 10));
        h.runAtTickTime(200, () -> h.succeedIf(() -> h.assertTrue(count(c, Items.CHICKEN) == 10, "Chicken " + count(c, Items.CHICKEN))));
    }

    /** The health of the game of 02.01, and a stomach long empty. */
    private static CompanionEntity wounded(GameTestHelper h) {
        CompanionEntity c = fighter(h, BLOCKS, false);
        c.setHealth(8.75F);
        return c;
    }

    /** Broken from two under it, with nearly all his health, and the column's blocks back in the bag. */
    private static void broken(GameTestHelper h, int radius, CompanionEntity c, EndCrystal crystal) { broken(h, radius, c, crystal, Items.COBBLESTONE); }

    private static void broken(GameTestHelper h, int radius, CompanionEntity c, EndCrystal crystal, Item block) {
        double floor = c.getY(), feet = crystal.getY() - 2;
        double[] last = {floor, c.getHealth()}, struck = {Double.NaN, Double.NaN};
        h.onEachTick(() -> {
            if (crystal.isAlive()) { last[0] = c.getY(); last[1] = c.getHealth(); return; }
            if (Double.isNaN(struck[0])) {
                struck[0] = last[0];
                struck[1] = last[1] - c.getHealth();
                System.out.println("CRYSTAL_BLOW radius=" + radius + " feetUnder=" + (crystal.getY() - last[0]) + " damage=" + struck[1]);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(crystal.isRemoved(), "The crystal stands; " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c));
            h.assertTrue(Math.abs(struck[0] - feet) < .1 && struck[1] <= 1 && c.isAlive(), "Struck from " + (crystal.getY() - struck[0]) + " under, took " + struck[1]);
            h.assertTrue(c.onGround() && c.getY() < floor + .5 && count(c, block) >= BLOCKS - 1,
                    "Still up, or the column left: " + (c.getY() - floor) + ", " + count(c, block));
        });
    }

    private static void armour(CompanionEntity c) {
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
    }

    private static EndCrystal tower(GameTestHelper h, int radius) { return tower(h, radius, TOP); }

    /** A pillar as the game makes them (SpikeFeature), the crystal on its bedrock, and a dragon with no mind high overhead. */
    static EndCrystal tower(GameTestHelper h, int radius, int top) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < 48; y++) h.setBlock(new BlockPos(x, y, z), y <= GROUND ? Blocks.BEDROCK : Blocks.AIR);
        for (int k = -radius; k <= radius; k++) for (int l = -radius; l <= radius; l++)
            if (k * k + l * l <= radius * radius + 1) for (int y = GROUND + 1; y <= top; y++) h.setBlock(new BlockPos(X + k, y, Z + l), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(X, top + 1, Z), Blocks.BEDROCK);
        Vec3 at = h.absoluteVec(new Vec3(X + .5, top + 2, Z + .5)), over = h.absoluteVec(new Vec3(16.5, top + 70, 16.5));
        EndCrystal crystal = new EndCrystal(h.getLevel(), at.x, at.y, at.z);
        h.getLevel().addFreshEntity(crystal);
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(h.getLevel());
        dragon.setNoAi(true);
        dragon.moveTo(over.x, over.y, over.z, 0, 0);
        h.getLevel().addFreshEntity(dragon);
        return crystal;
    }

    static CompanionEntity fighter(GameTestHelper h, int blocks, boolean bow) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), X, GROUND + 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        Vec3 beside = h.absoluteVec(new Vec3(X - 2.5, GROUND + 1, 7.5));
        owner.teleportTo(beside.x, beside.y, beside.z);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, blocks));
        c.setItem(1, new ItemStack(Items.IRON_SWORD));
        c.setItem(2, new ItemStack(Items.IRON_PICKAXE));
        if (bow) {
            c.setItem(3, new ItemStack(Items.BOW));
            c.setItem(4, new ItemStack(Items.ARROW, 16));
        }
        CompanionDragonArrows.setOn(c, false);
        return c;
    }

    static int count(CompanionEntity c, Item item) {
        int count = c.getMainHandItem().is(item) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
