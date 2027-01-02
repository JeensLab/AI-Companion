package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionCrystalCage;
import dev.aicompanion.entity.CompanionDragonArrows;
import dev.aicompanion.entity.CompanionEndCrystals;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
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

/** Issue 368: a crystal in iron bars is no longer the player's alone: he climbs up beside the pillar, breaks the bars, comes down and shoots it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCrystalCageTests {
    private static final int GROUND = 0, TOP = 14, X = 16, Z = 24, BLOCKS = 40;

    private CompanionCrystalCageTests() { }

    /** One dragon and one crystal at a time, as in CompanionEndCrystalTests: he looks for them farther than the next test stands. */
    private static void clean(ServerLevel level) {
        CompanionFixtureCleanup.afterAtomicTests(level);
        for (EnderDragon dragon : level.getDragons()) dragon.discard();
        java.util.List<EndCrystal> crystals = new java.util.ArrayList<>();
        for (var entity : level.getAllEntities()) if (entity instanceof EndCrystal crystal) crystals.add(crystal);
        crystals.forEach(EndCrystal::discard);
    }
    @AfterBatch(batch = "cage_open") public static void afterOpen(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_theirs") public static void afterTheirs(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_off") public static void afterOff(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_bare") public static void afterBare(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_stranded") public static void afterStranded(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_one_side") public static void afterOneSide(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_scratch") public static void afterScratch(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_part") public static void afterPart(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_part_hungry") public static void afterPartHungry(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_gone") public static void afterGone(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_healed") public static void afterHealed(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_enough") public static void afterEnough(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_hungry") public static void afterHungry(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "cage_stop") public static void afterStop(ServerLevel level) { clean(level); }

    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "cage_open")
    public static void heOpensTheCageAndShootsTheCrystal(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        CompanionEntity c = fighter(h, true);
        int[] near = {0};
        h.onEachTick(() -> { if (crystal.isAlive() && c.getY() > crystal.getY() - 3) near[0]++; });
        h.succeedWhen(() -> {
            h.assertTrue(crystal.isRemoved(), "The caged crystal stands; " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c));
            h.assertTrue(near[0] > 0 && c.isAlive() && c.getHealth() > 10, "Not from his column, or hurt by the blast: " + near[0] + ", health " + c.getHealth());
            h.assertTrue(count(c, Items.COBBLESTONE) >= BLOCKS - 2, "The column's blocks were left: " + count(c, Items.COBBLESTONE));
        });
    }

    /** The bars before his column are a player's by the time he is up: they stay, and he opens another side (review #842). */
    @GameTest(template = "tall_tree", timeoutTicks = 4000, batch = "cage_theirs")
    public static void barsAPlayerSetMeanwhileStay(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        CompanionEntity c = fighter(h, true);
        java.util.List<BlockPos> theirs = new java.util.ArrayList<>();
        double floor = c.getY();
        h.onEachTick(() -> {
            if (!crystal.isAlive()) return;
            for (BlockPos bar : theirs) h.assertTrue(h.getLevel().getBlockState(bar).is(Blocks.IRON_BARS), "The player's bar is broken at " + bar);
            if (!theirs.isEmpty() || c.getY() < floor + 4) return;
            var way = net.minecraft.core.Direction.getNearest(c.getX() - crystal.getX(), 0, c.getZ() - crystal.getZ());
            for (int up = -1; up <= 1; up++) {
                BlockPos bar = crystal.blockPosition().relative(way, 2).above(up);
                dev.aicompanion.entity.CompanionPlayerBuilds.get(h.getLevel().getServer()).record(c.getOwnerId(), h.getLevel(), bar, Blocks.IRON_BARS.defaultBlockState());
                theirs.add(bar);
            }
        });
        h.succeedWhen(() -> h.assertTrue(!theirs.isEmpty() && crystal.isRemoved() && c.isAlive(), CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c)));
    }

    /** Live, 01.01: up on what was left of a failed column he had no way to start another, and spent every try there in three seconds. */
    @GameTest(template = "tall_tree", timeoutTicks = 3400, batch = "cage_stranded")
    public static void strandedOnHighHeKeepsHisTriesForTheGround(GameTestHelper h) { stranded(h, caged(h), fighter(h, true)); }

    /** Blocks for the column up one side alone (review #857): the same side again once he is down, its failed search for a foot forgotten. */
    @GameTest(template = "tall_tree", timeoutTicks = 3400, batch = "cage_one_side")
    public static void strandedWithBlocksForOneSideHeStillOpensIt(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        for (BlockPos hole : new BlockPos[] {new BlockPos(X + 3, GROUND, Z), new BlockPos(X - 3, GROUND, Z), new BlockPos(X, GROUND, Z + 3)}) h.setBlock(hole, Blocks.AIR);
        CompanionEntity c = fighter(h, true);
        c.setItem(3, new ItemStack(Items.COBBLESTONE, TOP));
        stranded(h, crystal, c);
    }

    private static void stranded(GameTestHelper h, EndCrystal crystal, CompanionEntity c) {
        for (int y = GROUND + 1; y <= GROUND + 12; y++) h.setBlock(new BlockPos(X, y, 4), Blocks.BEDROCK);
        Vec3 top = h.absoluteVec(new Vec3(X + .5, GROUND + 13, 4.5));
        c.teleportTo(top.x, top.y, top.z);
        h.runAtTickTime(500, () -> {
            h.assertTrue(c.getY() > top.y - 1 && crystal.isAlive(), "SETUP: not stranded: " + c.getY());
            Vec3 down = h.absoluteVec(new Vec3(X + .5, GROUND + 1, 6.5));
            c.teleportTo(down.x, down.y, down.z);
        });
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && c.isAlive(), CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c)));
    }

    /** Live, 01.01: a scratch kept him from a high column, too small for a meal, and it does not heal on an empty stomach: nine minutes by the cage with a bag of food. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "cage_scratch")
    public static void aScratchIsEatenAwayBeforeTheColumn(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        CompanionEntity c = scratched(h);
        c.setItem(4, new ItemStack(Items.COOKED_CHICKEN, 4));
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && c.isAlive(), "health " + c.getHealth() + "; " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c)));
    }

    /** Armour leaves parts of a health, and a full stomach heals none of them: he eats all the same. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "cage_part")
    public static void aPartOfAHealthIsEatenAwayOnAFullStomach(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        CompanionEntity c = partHurt(h);
        c.setItem(4, new ItemStack(Items.COOKED_CHICKEN, 4));
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && c.isAlive(), "health " + c.getHealth() + "; " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c)));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "cage_part_hungry")
    public static void aPartOfAHealthWithNothingToEatIsToldToo(GameTestHelper h) { toldToFeedHim(h, caged(h), partHurt(h)); }

    /** The player broke the last cage while he was too hurt for it: a scratch is no reason to eat any more. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "cage_gone")
    public static void withTheCageGoneAScratchIsNotEatenAway(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        CompanionEntity c = scratched(h);
        c.setItem(4, new ItemStack(Items.COOKED_CHICKEN, 4));
        h.runAtTickTime(15, crystal::discard);
        h.runAtTickTime(300, () -> h.succeedIf(() -> h.assertTrue(c.getHealth() == 12 && count(c, Items.COOKED_CHICKEN) == 4, "Ate for no cage: health " + c.getHealth() + ", left " + count(c, Items.COOKED_CHICKEN))));
    }

    /** The wound heals by itself on the very tick he would sit down to eat (review #858): no meal is spent on it. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "cage_healed")
    public static void healedByHimselfHeEatsNothingForTheCage(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        CompanionEntity c = scratched(h);
        h.onEachTick(() -> {
            if (c.tickCount != 225) return;
            h.assertTrue(c.getHealth() == 12, "SETUP: health " + c.getHealth());
            fed(c, 5);
            c.setItem(4, new ItemStack(Items.COOKED_CHICKEN, 4));
        });
        h.runAtTickTime(320, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && c.getHealth() == 13 && count(c, Items.COOKED_CHICKEN) == 4,
                "Health " + c.getHealth() + ", left " + count(c, Items.COOKED_CHICKEN))));
    }

    /** One health short of what the column asks for, two short of whole (review #858): one beetroot is enough. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "cage_enough")
    public static void heEatsForTheCageNoMoreThanTheColumnAsks(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        CompanionEntity c = scratched(h);
        c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(14);
        c.setItem(4, new ItemStack(Items.BEETROOT, 4));
        h.runAtTickTime(160, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && c.getHealth() >= 13 && count(c, Items.BEETROOT) == 3,
                "Health " + c.getHealth() + ", left " + count(c, Items.BEETROOT) + "; " + CompanionEndCrystals.state(c) + "; said " + CompanionEndCrystals.said(c))));
    }

    /** The same with nothing to eat: he does not wait in silence, the cage is the player's. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "cage_hungry")
    public static void scratchedWithNothingToEatHeSaysTheCageIsThePlayers(GameTestHelper h) {
        toldToFeedHim(h, caged(h), scratched(h));
    }

    private static void toldToFeedHim(GameTestHelper h, EndCrystal crystal, CompanionEntity c) {
        h.succeedWhen(() -> h.assertTrue(crystal.isAlive() && CompanionEndCrystals.said(c).contains("Кристалл в клетке — его только ты: залезть и разбить. Или дай поесть — залезу сам."), "Said " + CompanionEndCrystals.said(c)));
    }

    private static void fed(CompanionEntity c, int satiety) {
        try {
            var field = CompanionEntity.class.getDeclaredField("satiety");
            field.setAccessible(true);
            field.setInt(c, satiety);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static CompanionEntity partHurt(GameTestHelper h) {
        CompanionEntity c = scratched(h);
        c.setHealth(12.5F);
        fed(c, 5);
        return c;
    }

    /** One health short of whole, and whole is what the column asks for. */
    private static CompanionEntity scratched(GameTestHelper h) {
        CompanionEntity c = fighter(h, true);
        c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(13);
        c.setHealth(12);
        return c;
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "cage_off")
    public static void switchedOffTheCageIsThePlayers(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        CompanionEntity c = fighter(h, true);
        CompanionCrystalCage.setOn(c, false);
        h.runAtTickTime(300, () -> h.succeedIf(() -> {
            h.assertTrue(crystal.isAlive() && count(c, Items.COBBLESTONE) == BLOCKS, "At the cage all the same: " + CompanionEndCrystals.state(c));
            h.assertTrue(CompanionEndCrystals.said(c).contains("Кристалл в клетке — его только ты: залезть и разбить."), "Said " + CompanionEndCrystals.said(c));
        }));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "cage_bare")
    public static void withNoPickaxeAndNoBlocksHeSaysWhatHeLacks(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        CompanionEntity c = fighter(h, false);
        h.runAtTickTime(300, () -> h.succeedIf(() -> {
            h.assertTrue(crystal.isAlive(), "The crystal is gone");
            h.assertTrue(CompanionEndCrystals.said(c).stream().anyMatch(line -> line.matches("Кристалл в клетке — его только ты: залезть и разбить\\. Или дай кирку и блоки на столб: \\d+ — залезу сам\\.")),
                    "Said " + CompanionEndCrystals.said(c));
        }));
    }

    /** «Стоп» half way up: the column comes down with him, the blocks are back in the bag and the crystal is let be. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "cage_stop")
    public static void toldToStopOnTheColumnHeComesDown(GameTestHelper h) {
        EndCrystal crystal = caged(h);
        CompanionEntity c = fighter(h, true);
        double floor = h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY();
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            if (stopped[0] || c.getY() < floor + 5) return;
            stopped[0] = true;
            CompanionEvents.executeAction((net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()), "stop", "", 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0], "He never climbed; " + CompanionEndCrystals.state(c));
            h.assertTrue(c.onGround() && c.getY() < floor + .5 && count(c, Items.COBBLESTONE) >= BLOCKS - 1, "Still up, or the column left: " + c.getY() + ", " + count(c, Items.COBBLESTONE));
            h.assertTrue(crystal.isAlive(), "The crystal is gone");
        });
    }

    /** A pillar as the game makes the two guarded ones (SpikeFeature, radius 2), the crystal on bedrock in the bars, and a dragon with no mind overhead. */
    private static EndCrystal caged(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < 48; y++) h.setBlock(new BlockPos(x, y, z), y <= GROUND ? Blocks.BEDROCK : Blocks.AIR);
        for (int k = -2; k <= 2; k++) for (int l = -2; l <= 2; l++) {
            if (k * k + l * l <= 5) for (int y = GROUND + 1; y <= TOP; y++) h.setBlock(new BlockPos(X + k, y, Z + l), Blocks.OBSIDIAN);
            for (int up = 0; up <= 3; up++) {
                boolean roof = up == 3, alongZ = Mth.abs(k) == 2 || roof, alongX = Mth.abs(l) == 2 || roof;
                if (alongZ || alongX) h.setBlock(new BlockPos(X + k, TOP + 1 + up, Z + l), Blocks.IRON_BARS.defaultBlockState().setValue(IronBarsBlock.NORTH, alongZ && l != -2)
                        .setValue(IronBarsBlock.SOUTH, alongZ && l != 2).setValue(IronBarsBlock.WEST, alongX && k != -2).setValue(IronBarsBlock.EAST, alongX && k != 2));
            }
        }
        h.setBlock(new BlockPos(X, TOP + 1, Z), Blocks.BEDROCK);
        Vec3 at = h.absoluteVec(new Vec3(X + .5, TOP + 2, Z + .5)), over = h.absoluteVec(new Vec3(16.5, GROUND + 44, 16.5));
        EndCrystal crystal = new EndCrystal(h.getLevel(), at.x, at.y, at.z);
        h.getLevel().addFreshEntity(crystal);
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(h.getLevel());
        dragon.setNoAi(true);
        dragon.moveTo(over.x, over.y, over.z, 0, 0);
        h.getLevel().addFreshEntity(dragon);
        return crystal;
    }

    private static CompanionEntity fighter(GameTestHelper h, boolean kit) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), X, GROUND + 1, 4);
        var owner = h.makeMockServerPlayerInLevel();
        Vec3 beside = h.absoluteVec(new Vec3(X - 2.5, GROUND + 1, 4.5));
        owner.teleportTo(beside.x, beside.y, beside.z);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItem(0, new ItemStack(Items.BOW));
        c.setItem(1, new ItemStack(Items.ARROW, 16));
        if (kit) {
            c.setItem(2, new ItemStack(Items.IRON_PICKAXE));
            c.setItem(3, new ItemStack(Items.COBBLESTONE, BLOCKS));
        }
        CompanionDragonArrows.setOn(c, false);
        return c;
    }

    private static int count(CompanionEntity c, Item item) {
        int count = c.getMainHandItem().is(item) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
