package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionTaskQueue;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The switches of the world-work mechanics: off, their work is refused or not started, and the companion stays as he was. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWorldActionSwitchTests {
    private static final int GROUND = 1;
    private static final BlockPos SMELT_FURNACE = new BlockPos(21, 1, 16), BREW_STAND = new BlockPos(18, 1, 16);

    /** Every order of the switched-off mechanics is refused honestly and starts no work. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void switchedOffOrdersAreRefused(GameTestHelper h) {
        CompanionEntity c = companion(h);
        CompanionTrading.setOn(c, false);
        CompanionScouting.setOn(c, false);
        refused(h, c, c.work.trading.begin(""), "выключена");
        refused(h, c, c.work.scouting.begin(), "выключена");
        h.assertFalse(CompanionTrading.allowed(c), "Trading allowed with the switch off");

        CompanionPen.setOn(c, false);
        CompanionBreeding.setOn(c, false);
        refused(h, c, c.work.pen.begin("cow", 1), "выключены");
        refused(h, c, c.work.breeding.begin("cow", 1), "выключено");

        CompanionFurnaceBatches.setOn(c, false);
        refused(h, c, c.startWork("smelt_items", "minecraft:raw_iron", 1), "выключена");
        c.setItem(2, new ItemStack(Items.RAW_IRON, 1));
        var obtain = c.obtainPlan("minecraft:iron_ingot", 1);
        h.assertTrue(obtain.refused() && obtain.refusal().contains("выключена"), "An obtain needing the furnace was not refused at once: " + obtain);

        CompanionSorting.setOn(c, false);
        refused(h, c, c.startWork("sort_chests", "", 1), "выключена");

        CompanionEndPortal.setOn(c, false);
        refused(h, c, c.startWork("open_end_portal", "", 1), "выключен");

        CompanionGolem.setOn(c, false);
        refused(h, c, c.startWork("build_golem", "iron", 1), "выключена");

        CompanionGrinding.setOn(c, false);
        refused(h, c, CompanionGrinding.repair(c, "pickaxe"), "выключена");
        refused(h, c, c.work.grinding.begin("pickaxe", 1, ""), "выключено");

        CompanionComposting.setOn(c, false);
        refused(h, c, c.startWork("compost_items", "scrap", 1), "выключен");

        CompanionFishing.setOn(c, false);
        h.assertFalse(CompanionFishing.allowed(c), "Fishing allowed with the switch off");
        refused(h, c, c.startWork("fish", "fish", 1), "выключена");

        CompanionEating.setOn(c, false);
        refused(h, c, c.meals.order(), "выключена");
        h.assertTrue(!c.hasActiveWorkOrder() && !c.isWorking(), "A refused order still started work");
        h.succeed();
    }

    /** Eating off: no meal starts by itself, no bite is taken and the full stomach heals nothing. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void switchedOffEatingNeitherEatsNorHeals(GameTestHelper h) {
        CompanionEntity c = companion(h);
        c.setItem(0, new ItemStack(Items.BREAD, 2));
        h.assertTrue(CompanionEating.hasFood(c) && CompanionEating.hasMeal(c), "Bread is no food with eating on");
        CompanionEating.setOn(c, false);
        h.assertFalse(CompanionEating.hasFood(c), "Food counted for other mechanics with eating off");
        h.assertFalse(CompanionEating.hasMeal(c), "A meal counted for other mechanics with eating off");
        c.setHealth(5);
        c.satiety = 10;
        c.lastHurtTick = c.tickCount - 1000;
        h.runAfterDelay(100, () -> {
            h.assertTrue(c.getHealth() == 5, "The full stomach healed him with eating off: " + c.getHealth());
            h.assertTrue(c.eatTicks == 0 && count(c, Items.BREAD) == 2, "He ate with eating off");
            h.succeed();
        });
    }

    /** The water bucket off: a hurtful fall is taken as it is, and the bucket stays in his bag. */
    @GameTest(template = "empty", timeoutTicks = 120, skyAccess = true)
    public static void switchedOffWaterBucketDoesNotCatchTheFall(GameTestHelper h) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        CompanionEntity c = companion(h, new Vec3(4.5, 10, 4.5));
        CompanionWaterBucket.setClutch(c, false);
        c.setItem(0, new ItemStack(Items.WATER_BUCKET));
        h.succeedWhen(() -> {
            h.assertTrue(c.onGround(), "He has not landed");
            h.assertTrue(c.getHealth() < c.getMaxHealth(), "The fall hurt him nothing: " + c.getHealth());
            h.assertTrue(count(c, Items.WATER_BUCKET) == 1, "The water bucket was spent with the switch off");
        });
    }

    /** Cover off: a hit by a shooter he cannot reach does not start his way behind cover. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void switchedOffCoverDoesNotStart(GameTestHelper h) {
        for (int x = 0; x < 24; x++) for (int z = 0; z < 24; z++) for (int y = 0; y <= GROUND + 10; y++) {
            boolean border = x == 0 || x == 23 || z == 0 || z == 23;
            h.setBlock(new BlockPos(x, y, z), y <= GROUND || border && y <= GROUND + 4 ? Blocks.BEDROCK : Blocks.AIR);
        }
        for (int x = 6; x <= 10; x++) for (int y = GROUND + 1; y <= GROUND + 4; y++) h.setBlock(new BlockPos(x, y, 6), Blocks.STONE);
        CompanionEntity c = companion(h, new Vec3(8.5, GROUND + 1, 8.5));
        CompanionEvents.executeAction(owner(c), "wait", "", 1);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        c.setItem(0, new ItemStack(Items.BREAD, 8));
        c.setHealth(10);
        Blaze blaze = h.spawn(EntityType.BLAZE, 8, GROUND + 7, 14);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        var player = owner(c);
        BlockPos stand = h.absolutePos(new BlockPos(14, GROUND + 1, 16));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        boolean[] started = {false}, afterOff = {false};
        h.onEachTick(() -> {
            if (h.getTick() >= 2 && h.getTick() < 18) started[0] |= covering(c);
            if (h.getTick() >= 40 && h.getTick() < 100) afterOff[0] |= covering(c);
        });
        h.runAtTickTime(2, () -> {
            var fireball = new SmallFireball(h.getLevel(), blaze, Vec3.ZERO);
            c.hurt(h.getLevel().damageSources().fireball(fireball, blaze), 1);
        });
        h.runAtTickTime(18, () -> {
            h.assertTrue(started[0], "Cover did not start with the switch on in this scene");
            CompanionWaterBucket.setCover(c, false);
        });
        h.runAtTickTime(40, () -> {
            var fireball = new SmallFireball(h.getLevel(), blaze, Vec3.ZERO);
            c.hurt(h.getLevel().damageSources().fireball(fireball, blaze), 1);
        });
        h.runAtTickTime(100, () -> {
            h.assertFalse(afterOff[0], "Cover started with the switch off");
            h.succeed();
        });
    }

    private static boolean covering(CompanionEntity c) {
        for (var goal : c.goalSelector.getAvailableGoals())
            if (goal.isRunning() && goal.getGoal().getClass().getSimpleName().equals("CompanionCover")) return true;
        return false;
    }

    /** The End crystals off: a real dragon and pillar crystal, his reflex wants none and the dragon waits for the player's crystals. */
    @GameTest(template = "tall_tree", batch = "world_switch_crystals", timeoutTicks = 300)
    public static void switchedOffDragonCrystalsAreNotWanted(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = GROUND; y <= GROUND + 31; y++)
            h.setBlock(new BlockPos(x, y, z), y == GROUND ? Blocks.END_STONE : Blocks.AIR);
        EndCrystal crystal = pillarCrystal(h);
        EnderDragon dragon = dragon(h);
        CompanionEntity c = crystalArcher(h);
        long[] tested = {-1};
        h.onEachTick(() -> {
            if (tested[0] < 0) {
                if (!c.endCrystals.wanted()) return;
                tested[0] = h.getTick();
                CompanionEndCrystals.setOn(c, false);
                var answer = c.endCrystals.ordered(owner(c));
                h.assertTrue(answer.message().contains("за тобой") || answer.message().contains("твои"),
                        "Order did not leave the crystals to the player: " + answer.message());
                h.assertFalse(answer.message().contains("сначала кристаллы"), "Order promised crystals: " + answer.message());
                return;
            }
            if (h.getTick() == tested[0] + 30) {
                h.assertFalse(c.endCrystals.wanted(), "A crystal was wanted with the switch off");
                h.assertFalse(CompanionEndCrystals.shooting(c), "He shot with the crystals switched off");
                h.assertTrue(crystal.isAlive(), "The crystal was broken with the switch off");
                h.assertFalse(new CompanionEndCrystals.CrystalGoal(c).canUse(), "He went for the dragon while the crystals still stand");
                crystal.discard();
            }
            if (h.getTick() == tested[0] + 80) {
                h.assertFalse(c.endCrystals.wanted(), "A crystal was wanted with the switch off");
                h.assertTrue(new CompanionEndCrystals.CrystalGoal(c).canUse(), "He did not go for the dragon once the crystals were gone");
                h.succeed();
            }
        });
    }

    /** The End crystals off before the fight starts: the standing crystal is the player's, and once it is gone the dragon is his again. */
    @GameTest(template = "tall_tree", batch = "world_switch_crystals_off", timeoutTicks = 300)
    public static void switchedOffDragonCrystalsBeforeFightLeaveTheCrystalToThePlayer(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = GROUND; y <= GROUND + 31; y++)
            h.setBlock(new BlockPos(x, y, z), y == GROUND ? Blocks.END_STONE : Blocks.AIR);
        EndCrystal crystal = pillarCrystal(h);
        dragon(h);
        CompanionEntity c = crystalArcher(h);
        CompanionEndCrystals.setOn(c, false);
        h.onEachTick(() -> {
            if (h.getTick() == 30) {
                h.assertFalse(c.endCrystals.wanted(), "A crystal was wanted with the switch off from before the fight");
                h.assertTrue(CompanionEndCrystals.crystalsLeft(c), "A standing crystal was not counted with the switch off before the fight");
                h.assertFalse(CompanionEndCrystals.shooting(c), "He shot with the switch off before the fight");
                h.assertTrue(crystal.isAlive(), "The crystal was broken with the switch off before the fight");
                h.assertFalse(new CompanionEndCrystals.CrystalGoal(c).canUse(), "He went for the dragon while the crystal stood");
                crystal.discard();
            }
            if (h.getTick() == 80) {
                h.assertFalse(CompanionEndCrystals.crystalsLeft(c), "crystalsLeft must be false once the crystal is gone");
                h.assertTrue(new CompanionEndCrystals.CrystalGoal(c).canUse(), "He did not go for the dragon once the crystal was gone");
                h.succeed();
            }
        });
    }

    /** Smelting off with a player's order waiting for its batch: the started batch is still finished and collected. */
    @GameTest(template = "tall_tree", batch = "world_switch_smelt", timeoutTicks = 2400)
    public static void switchedOffSmeltingStillCollectsAStartedBatch(GameTestHelper h) {
        CompanionEntity c = wideCompanion(h);
        BlockPos furnace = new BlockPos(19, 1, 16);
        h.setBlock(furnace, Blocks.FURNACE);
        c.setItem(0, new ItemStack(Items.BEEF, 4));
        c.setItem(1, new ItemStack(Items.COAL, 2));
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), c.getOwnerId());
        var smelt = link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef")), "gametest-switch-smelt", () -> false);
        boolean[] off = {false};
        h.onEachTick(() -> {
            if (off[0] || link.tasks().stream().noneMatch(view -> view.steps().getFirst().type().equals("smelt_items")
                    && view.status() == CompanionTaskQueue.Status.WAITING)) return;
            CompanionFurnaceBatches.setOn(c, false);
            off[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(off[0], "The batch was never parked before the switch went off: " + c.getLastTaskResult());
            h.assertTrue(smelt.isDone(), "The waiting order did not end with smelting off: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.COOKED_BEEF) == 4 && ((net.minecraft.world.Container) h.getBlockEntity(furnace)).isEmpty()
                    && c.batches().summaries().isEmpty(), "The started batch was not collected: " + c.getStoredItemsSummary() + " " + c.batches().summaries());
            link.close();
        });
    }

    /** Smelting off with a cooked batch: the named collect refuses honestly, and «продолжай» goes on instead of blaming smelting. */
    @GameTest(template = "tall_tree", batch = "world_switch_smelt_off", timeoutTicks = 2400)
    public static void switchedOffSmeltingRefusesCollectAndResumeGoesOn(GameTestHelper h) {
        CompanionEntity c = wideCompanion(h);
        BlockPos furnace = new BlockPos(19, 1, 16);
        h.setBlock(furnace, Blocks.FURNACE);
        c.setItem(0, new ItemStack(Items.BEEF, 4));
        c.setItem(1, new ItemStack(Items.COAL, 2));
        CompanionFurnaceBatches.setOn(c, false);
        h.assertTrue(c.parked.collectOrphan(false, "") == null, "A collect without a batch still blamed the smelting switch");
        CompanionFurnaceBatches.setOn(c, true);
        h.assertTrue(CompanionEvents.executeAction(owner(c), "smelt_items", "minecraft:beef", 4).success(), "Smelt order not accepted");
        c.markDeedParkable(c.activeWorkId());
        boolean[] checked = {false};
        h.onEachTick(() -> {
            if (checked[0]) return;
            if (c.hasActiveWorkOrder() || c.batches().summaries().stream().noneMatch(CompanionFurnaceBatches.Summary::orphan)) return;
            checked[0] = true;
            CompanionFurnaceBatches.setOn(c, false);
            var collect = CompanionEvents.executeAction(owner(c), "collect_smelt", "", 1);
            h.assertTrue(!collect.success() && collect.message().contains("выключена"), "A named collect was not refused: " + collect.message());
            var resumed = CompanionEvents.executeAction(owner(c), "goal_resume", "", 1);
            h.assertTrue(!resumed.message().contains("Плавка"), "«Продолжай» stopped at the smelting refusal: " + resumed.message());
            h.assertTrue(!c.hasActiveWorkOrder(), "A work started on a refused resume: " + resumed.message());
            h.succeed();
        });
    }

    /** Smelting off with a stopped brew and an orphan batch: «продолжай» does not stop at the smelt refusal and resumes the brew. */
    @GameTest(template = "tall_tree", batch = "world_switch_smelt_brew", timeoutTicks = 3600)
    public static void switchedOffSmeltingStillResumesBrew(GameTestHelper h) {
        CompanionEntity c = wideCompanion(h);
        h.setBlock(BREW_STAND, Blocks.BREWING_STAND);
        ItemStack water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        for (int slot = 0; slot < 3; slot++) c.setItem(slot, water.copy());
        c.setItem(3, new ItemStack(Items.NETHER_WART));
        c.setItem(4, new ItemStack(Items.GLISTERING_MELON_SLICE));
        c.setItem(5, new ItemStack(Items.BLAZE_POWDER));
        h.assertTrue(CompanionEvents.executeAction(owner(c), "brew_potions", "healing", 3).success(), "Brew order not accepted");
        h.assertTrue(CompanionEvents.executeAction(owner(c), "stop", "", 1).success(), "Stop refused");
        startOrphanSmelt(h, c);
        boolean[] off = {false}, resumed = {false};
        h.onEachTick(() -> {
            hurryBrew(h, BREW_STAND);
            if (!off[0]) {
                if (!smeltParked(c)) return;
                off[0] = true;
                CompanionFurnaceBatches.setOn(c, false);
                return;
            }
            if (resumed[0]) return;
            resumed[0] = true;
            var result = CompanionEvents.executeAction(owner(c), "goal_resume", "", 1);
            h.assertTrue(result.success() && !result.message().contains("Плавка"), "Brew did not resume past the smelt refusal: " + result.message());
            h.assertTrue(c.work.job == CompanionWork.Job.BREW, "«Продолжай» did not go back to the brew: " + c.work.job + " " + result.message());
        });
        h.succeedWhen(() -> {
            h.assertTrue(off[0] && resumed[0], "No resume past the smelt refusal: " + c.getLastTaskResult());
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Brew still active: " + c.getLastTaskResult());
            h.assertTrue(healingPotions(c) == 3, "The resumed brew did not finish: " + c.getStoredItemsSummary() + " | " + c.getLastTaskResult());
        });
    }

    /** Smelting off with a stopped walk and an orphan batch: «продолжай» goes back to the walk instead of stopping at the smelt refusal. */
    @GameTest(template = "tall_tree", batch = "world_switch_smelt_walk", timeoutTicks = 2400)
    public static void switchedOffSmeltingStillResumesWalk(GameTestHelper h) {
        CompanionEntity c = wideCompanion(h);
        h.assertTrue(CompanionEvents.executeAction(owner(c), "walk_heading", "east", 60).success(), "Walk not accepted");
        h.runAfterDelay(20, () -> {
            h.assertTrue(CompanionEvents.executeAction(owner(c), "stop", "", 1).success(), "Stop refused");
            startOrphanSmelt(h, c);
        });
        boolean[] off = {false}, resumed = {false};
        h.onEachTick(() -> {
            if (!off[0]) {
                if (!smeltParked(c)) return;
                off[0] = true;
                CompanionFurnaceBatches.setOn(c, false);
                return;
            }
            if (resumed[0]) return;
            resumed[0] = true;
            var result = CompanionEvents.executeAction(owner(c), "goal_resume", "", 1);
            h.assertTrue(result.success() && !result.message().contains("Плавка"), "Walk did not resume past the smelt refusal: " + result.message());
            h.assertTrue(c.work.job == CompanionWork.Job.COURSE && c.isWorking(), "«Продолжай» did not go back to the walk: " + c.work.job + " " + result.message());
            h.succeed();
        });
    }

    /** Smelting off with a paused pickaxe goal and an orphan batch: «продолжай» resumes the goal instead of stopping at the smelt refusal. */
    @GameTest(template = "tall_tree", batch = "world_switch_smelt_goal", timeoutTicks = 2400)
    public static void switchedOffSmeltingStillResumesGoal(GameTestHelper h) {
        CompanionEntity c = wideCompanion(h);
        h.assertTrue(CompanionEvents.executeAction(owner(c), "goal_pickaxes", "", 1).success(), "Pickaxe goal not accepted");
        h.assertTrue(CompanionEvents.executeAction(owner(c), "wait", "", 1).success(), "Wait refused");
        h.assertTrue(c.goals().state() == CompanionGoals.State.PAUSED_PLAYER, "The goal did not pause: " + c.goals().status());
        startOrphanSmelt(h, c);
        boolean[] off = {false}, resumed = {false};
        h.onEachTick(() -> {
            if (!off[0]) {
                if (!smeltParked(c)) return;
                off[0] = true;
                CompanionFurnaceBatches.setOn(c, false);
                return;
            }
            if (resumed[0]) return;
            resumed[0] = true;
            var result = CompanionEvents.executeAction(owner(c), "goal_resume", "", 1);
            h.assertTrue(result.success() && !result.message().contains("Плавка"), "Goal did not resume past the smelt refusal: " + result.message());
            h.assertTrue(c.goals().state() == CompanionGoals.State.ACTIVE, "The goal was not taken up: " + c.goals().status() + " " + result.message());
            h.succeed();
        });
    }

    /** Smelting off with an orphan batch whose furnace is gone: the lost batch is released and reported, not kept for ever. */
    @GameTest(template = "tall_tree", batch = "world_switch_smelt_lost", timeoutTicks = 2400)
    public static void switchedOffSmeltingStillReleasesALostBatch(GameTestHelper h) {
        CompanionEntity c = wideCompanion(h);
        startOrphanSmelt(h, c);
        boolean[] off = {false}, released = {false};
        h.onEachTick(() -> {
            if (!off[0]) {
                if (!smeltParked(c)) return;
                off[0] = true;
                CompanionFurnaceBatches.setOn(c, false);
                h.setBlock(SMELT_FURNACE, Blocks.AIR);
                return;
            }
            if (released[0] || !c.batches().summaries().isEmpty()) return;
            released[0] = true;
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("печей с продуктом не осталось")),
                    "No word about the lost batch: " + c.autonomy().said());
            h.succeed();
        });
    }

    @AfterBatch(batch = "world_switch_crystals")
    public static void afterCrystals(ServerLevel level) {
        for (EnderDragon dragon : level.getDragons()) dragon.discard();
        for (var entity : level.getAllEntities()) if (entity instanceof EndCrystal crystal) crystal.discard();
        for (var entity : level.getAllEntities()) if (entity instanceof CompanionEntity companion) companion.discard();
    }

    @AfterBatch(batch = "world_switch_smelt")
    public static void afterSmelt(ServerLevel level) { afterCrystals(level); }

    @AfterBatch(batch = "world_switch_smelt_off")
    public static void afterSmeltOff(ServerLevel level) { afterCrystals(level); }

    @AfterBatch(batch = "world_switch_crystals_off")
    public static void afterCrystalsOff(ServerLevel level) { afterCrystals(level); }

    @AfterBatch(batch = "world_switch_smelt_brew")
    public static void afterSmeltBrew(ServerLevel level) { afterCrystals(level); }

    @AfterBatch(batch = "world_switch_smelt_walk")
    public static void afterSmeltWalk(ServerLevel level) { afterCrystals(level); }

    @AfterBatch(batch = "world_switch_smelt_goal")
    public static void afterSmeltGoal(ServerLevel level) { afterCrystals(level); }

    @AfterBatch(batch = "world_switch_smelt_lost")
    public static void afterSmeltLost(ServerLevel level) { afterCrystals(level); }

    private static EndCrystal pillarCrystal(GameTestHelper h) {
        BlockPos top = new BlockPos(16, GROUND + 8, 26);
        for (int y = GROUND + 1; y <= top.getY(); y++) h.setBlock(top.atY(y), y == top.getY() ? Blocks.BEDROCK : Blocks.OBSIDIAN);
        EndCrystal crystal = EntityType.END_CRYSTAL.create(h.getLevel());
        BlockPos at = h.absolutePos(top.above());
        crystal.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        h.getLevel().addFreshEntity(crystal);
        return crystal;
    }

    private static EnderDragon dragon(GameTestHelper h) {
        Vec3 at = h.absoluteVec(new Vec3(16.5, GROUND + 24, 16.5));
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(h.getLevel());
        dragon.moveTo(at.x, at.y, at.z, 0, 0);
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }

    private static CompanionEntity crystalArcher(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, GROUND + 1, 4);
        var player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(13, GROUND + 1, 4));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setItem(0, new ItemStack(Items.BOW));
        c.setItem(1, new ItemStack(Items.ARROW, 16));
        c.setFollowing(true);
        c.setSearchRadius(16);
        return c;
    }

    private static CompanionEntity wideCompanion(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setSearchRadius(16);
        return c;
    }

    private static void startOrphanSmelt(GameTestHelper h, CompanionEntity c) {
        h.setBlock(SMELT_FURNACE, Blocks.FURNACE);
        c.setItem(10, new ItemStack(Items.RAW_IRON, 4));
        c.setItem(11, new ItemStack(Items.COAL, 2));
        h.assertTrue(CompanionEvents.executeAction(owner(c), "smelt_items", "minecraft:raw_iron", 4).success(), "Smelt order not accepted");
        c.markDeedParkable(c.activeWorkId());
    }

    private static boolean smeltParked(CompanionEntity c) {
        var batches = c.batches().summaries();
        return batches.size() == 1 && batches.getFirst().orphan() && !c.hasActiveWorkOrder();
    }

    private static void hurryBrew(GameTestHelper h, BlockPos pos) {
        if (!(h.getBlockEntity(pos) instanceof BrewingStandBlockEntity stand)) return;
        var registries = h.getLevel().registryAccess();
        var tag = stand.saveWithoutMetadata(registries);
        if (tag.getShort("BrewTime") <= 20) return;
        tag.putShort("BrewTime", (short) 20);
        stand.loadWithComponents(tag, registries);
    }

    private static int healingPotions(CompanionEntity c) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            ItemStack stack = c.getItem(slot);
            if (stack.is(Items.POTION) && stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.HEALING))
                count += stack.getCount();
        }
        return count;
    }

    private static void refused(GameTestHelper h, CompanionEntity c, CompanionActionResult result, String word) {
        h.assertTrue(!result.success(), "A switched-off order was accepted: " + result.message());
        h.assertTrue(result.message().contains(word), "The refusal did not name the switch: " + result.message());
        h.assertTrue(!c.isWorking() && !c.hasActiveWorkOrder(), "A refused order started work: " + result.message());
    }

    private static CompanionEntity companion(GameTestHelper h) { return companion(h, new Vec3(4.5, 1, 4.5)); }

    private static CompanionEntity companion(GameTestHelper h, Vec3 at) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) if (h.getBlockState(new BlockPos(x, 0, z)).isAir())
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at);
        var player = h.makeMockServerPlayerInLevel();
        var stand = h.absoluteVec(new Vec3(2.5, 1, 2.5));
        player.teleportTo(stand.x, stand.y, stand.z);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setSearchRadius(16);
        return c;
    }

    private static ServerPlayer owner(CompanionEntity c) {
        return c.level().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
