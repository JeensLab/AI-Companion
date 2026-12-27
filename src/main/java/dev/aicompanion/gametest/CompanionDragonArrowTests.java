package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionArrowFlight;
import dev.aicompanion.entity.CompanionDragonArrows;
import dev.aicompanion.entity.CompanionDragonBlade;
import dev.aicompanion.entity.CompanionEndCrystals;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Oleg's arrows at the dragon itself. It hovers in its first phase over the arena, its body where its parts are. Each test in a batch of its own,
 * the dragon gone after it: he looks for one 192 blocks round him (CompanionEndCrystalTests).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDragonArrowTests {
    private static final int GROUND = 1, HIGH = GROUND + 24, ARROWS = 16;

    private CompanionDragonArrowTests() { }

    private static void clean(ServerLevel level) {
        CompanionFixtureCleanup.afterAtomicTests(level);
        for (EnderDragon dragon : level.getDragons()) dragon.discard();
        java.util.List<Entity> crystals = new java.util.ArrayList<>();
        for (Entity entity : level.getAllEntities()) if (entity instanceof EndCrystal) crystals.add(entity);
        crystals.forEach(Entity::discard);
    }
    @AfterBatch(batch = "dragon_arrows_only") public static void afterArrowsOnly(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "dragon_neither") public static void afterNeither(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "dragon_hurt") public static void afterHurt(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "dragon_sits") public static void afterSits(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "dragon_shot") public static void afterShot(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "dragon_off") public static void afterOff(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "dragon_crystal") public static void afterCrystal(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "dragon_caged") public static void afterCaged(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "dragon_left") public static void afterLeft(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "dragon_guard") public static void afterGuard(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "dragon_stop") public static void afterStop(ServerLevel level) { clean(level); }

    /** The same arrow of a Power bow from the player, from him and from a skeleton: his takes off what the player's does, the skeleton's nothing, and his nothing either with the switch off. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "dragon_hurt")
    public static void hisArrowHurtsTheDragonAsThePlayersDoes(GameTestHelper h) {
        CompanionEntity companion = archer(h, false);
        companion.setItem(0, ItemStack.EMPTY);
        EnderDragon dragon = dragon(h);
        Entity player = player(h, companion), skeleton = h.spawn(EntityType.SKELETON, new BlockPos(4, GROUND + 1, 4));
        ItemStack bow = new ItemStack(Items.BOW);
        bow.enchant(h.getLevel().registryAccess().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.POWER), 5);
        float[] hurt = new float[4];
        Entity[] archers = {player, companion, skeleton, companion};
        for (int i = 0; i < archers.length; i++) {
            int one = i;
            h.runAtTickTime(10 + 40 * i, () -> {
                dragon.setHealth(dragon.getMaxHealth());
                dragon.invulnerableTime = 0;
                CompanionDragonArrows.setOn(companion, one != 3);
                Vec3 under = dragon.position().add(0, -4, 0);
                Arrow arrow = new Arrow(h.getLevel(), under.x, under.y, under.z, new ItemStack(Items.ARROW), bow);
                arrow.setOwner(archers[one]);
                arrow.shoot(0, 1, 0, 3F, 0F);
                h.getLevel().addFreshEntity(arrow);
            });
            h.runAtTickTime(40 + 40 * i, () -> hurt[one] = dragon.getMaxHealth() - dragon.getHealth());
        }
        h.runAtTickTime(170, () -> h.succeedIf(() -> {
            h.assertTrue(hurt[0] > 0, "SETUP: the player's arrow did nothing");
            h.assertTrue(Math.abs(hurt[1] - hurt[0]) < .01, "His arrow did " + hurt[1] + ", the player's " + hurt[0]);
            h.assertTrue(hurt[2] == 0, "A skeleton's arrow did " + hurt[2]);
            h.assertTrue(hurt[3] == 0, "Switched off, his arrow did " + hurt[3]);
        }));
    }

    /** No crystal stands: his arrows go to the dragon and hurt it, real ones out of his bag, and he says so once. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "dragon_shot")
    public static void withNoCrystalLeftHeShootsTheDragon(GameTestHelper h) {
        CompanionEntity companion = archer(h, true);
        EnderDragon dragon = dragon(h);
        h.succeedWhen(() -> {
            h.assertTrue(dragon.getHealth() < dragon.getMaxHealth() - 5, "The dragon has " + dragon.getHealth() + ", arrows left " + arrows(companion));
            h.assertTrue(arrows(companion) < ARROWS, "Hurt with no arrow of his spent");
            h.assertTrue(CompanionEndCrystals.said(companion).equals(java.util.List.of("Стреляю по дракону.")), "Said " + CompanionEndCrystals.said(companion));
        });
    }

    /** The sword's switch off, the arrows' on: the flying dragon gets his arrows all the same. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "dragon_arrows_only")
    public static void withTheSwordOffHeStillShootsTheDragon(GameTestHelper h) {
        CompanionEntity companion = archer(h, true);
        CompanionDragonBlade.setOn(companion, false);
        EnderDragon dragon = dragon(h);
        h.succeedWhen(() -> h.assertTrue(dragon.getHealth() < dragon.getMaxHealth() - 5 && arrows(companion) < ARROWS, "The dragon has " + dragon.getHealth() + ", arrows left " + arrows(companion)));
    }

    /** Both switches off: the crystal is still his to shoot, the dragon after it is left alone. */
    @GameTest(template = "tall_tree", timeoutTicks = 800, batch = "dragon_neither")
    public static void withBothSwitchesOffHeShootsOnlyTheCrystal(GameTestHelper h) {
        CompanionEntity companion = archer(h, false);
        CompanionDragonBlade.setOn(companion, false);
        EndCrystal crystal = crystal(h);
        EnderDragon dragon = dragon(h);
        int[] left = {-1, 0};
        h.onEachTick(() -> {
            if (CompanionEndCrystals.said(companion).contains("Стреляю по дракону.")) h.fail("He shot the dragon with both switches off");
            if (!crystal.isRemoved()) return;
            // The crystal's blast may scratch it, so the dragon's health is not looked at: no arrow of his leaves the bag after the crystal.
            if (left[0] < 0) left[0] = arrows(companion);
            else if (arrows(companion) < left[0]) h.fail("Arrows at the dragon after the crystal: " + (left[0] - arrows(companion)) + ", it has " + dragon.getHealth());
            left[1]++;
        });
        h.succeedWhen(() -> h.assertTrue(left[1] > 150, "Not yet: crystal " + (crystal.isRemoved() ? "broken" : "stands") + ", said " + CompanionEndCrystals.said(companion)));
    }

    /** Sitting on the portal it shrugs arrows off: none is spent on it. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "dragon_sits")
    public static void noArrowIsSpentOnASittingDragon(GameTestHelper h) {
        CompanionEntity companion = archer(h, true);
        EnderDragon dragon = dragon(h);
        h.onEachTick(() -> { if (dragon.getPhaseManager().getCurrentPhase().getPhase() != EnderDragonPhase.SITTING_ATTACKING) dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_ATTACKING); });
        h.runAtTickTime(150, () -> h.succeedIf(() -> h.assertTrue(arrows(companion) == ARROWS, "Arrows at a sitting dragon: " + (ARROWS - arrows(companion)))));
    }

    /** The player's switch off: the dragon is the player's, as before. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "dragon_off")
    public static void switchedOffHeLeavesTheDragonAlone(GameTestHelper h) {
        CompanionEntity companion = archer(h, false);
        EnderDragon dragon = dragon(h);
        h.runAtTickTime(150, () -> h.succeedIf(() -> h.assertTrue(arrows(companion) == ARROWS && dragon.getHealth() == dragon.getMaxHealth(), "Arrows at the dragon: " + (ARROWS - arrows(companion)))));
    }

    /** «Стоп» keeps him from the dragon as from the crystals. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "dragon_stop")
    public static void toldToStopHeLeavesTheDragonAlone(GameTestHelper h) {
        CompanionEntity companion = archer(h, true);
        dragon(h);
        h.runAtTickTime(2, () -> CompanionEvents.executeAction(player(h, companion), "stop", "", 1));
        h.runAtTickTime(150, () -> h.succeedIf(() -> h.assertTrue(arrows(companion) == ARROWS, "Arrows after «стоп»: " + (ARROWS - arrows(companion)))));
    }

    /** A caged crystal stands, the player's to break, and heals the dragon: no arrow at the dragon till it is gone. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "dragon_caged")
    public static void whileACagedCrystalHealsTheDragonHeKeepsHisArrows(GameTestHelper h) {
        CompanionEntity companion = archer(h, true);
        EndCrystal crystal = crystal(h);
        BlockPos at = crystal.blockPosition();
        for (BlockPos cell : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 2, 2)))
            if (Math.abs(cell.getX() - at.getX()) == 2 || Math.abs(cell.getZ() - at.getZ()) == 2) h.getLevel().setBlockAndUpdate(cell, Blocks.IRON_BARS.defaultBlockState());
        dragon(h);
        h.runAtTickTime(150, () -> {
            h.assertTrue(arrows(companion) == ARROWS, "Arrows with a caged crystal standing: " + (ARROWS - arrows(companion)));
            crystal.discard();
        });
        h.runAfterDelay(151, () -> h.succeedWhen(() -> h.assertTrue(arrows(companion) < ARROWS, "No arrow with the caged crystal gone; said " + CompanionEndCrystals.said(companion))));
    }

    /** A crystal in the open heals it: the crystal goes first, the dragon after it. */
    @GameTest(template = "tall_tree", timeoutTicks = 800, batch = "dragon_crystal")
    public static void theCrystalGoesBeforeTheDragon(GameTestHelper h) {
        CompanionEntity companion = archer(h, true);
        EndCrystal crystal = crystal(h);
        dragon(h);
        h.onEachTick(() -> {
            if (crystal.isAlive() && CompanionEndCrystals.said(companion).contains("Стреляю по дракону.")) h.fail("He shot the dragon with the crystal standing");
        });
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() && CompanionEndCrystals.said(companion).contains("Стреляю по дракону."), "Said " + CompanionEndCrystals.said(companion)));
    }

    /** Following, he does not stand shooting while the player walks off. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "dragon_left")
    public static void thePlayerGoneFarHeComesAfterThem(GameTestHelper h) { comesAfterThePlayer(h, false); }

    /** Nor guarding. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "dragon_guard")
    public static void guardingThePlayerGoneFarHeComesAfterThem(GameTestHelper h) { comesAfterThePlayer(h, true); }

    private static void comesAfterThePlayer(GameTestHelper h, boolean guarding) {
        CompanionEntity companion = archer(h, true);
        if (guarding) companion.setProtecting(true);
        dragon(h);
        Vec3 away = h.absoluteVec(new Vec3(16.5, GROUND + 1, 28.5));
        h.runAtTickTime(60, () -> {
            h.assertTrue(arrows(companion) < ARROWS, "SETUP: he was not shooting yet");
            player(h, companion).teleportTo(away.x, away.y, away.z);
        });
        h.runAfterDelay(61, () -> h.succeedWhen(() -> h.assertTrue(companion.position().distanceTo(away) < 12, "He is " + companion.position().distanceTo(away) + " from the player")));
    }

    /** A real arrow sent by the worked-out flight meets what flies a circle, from eight points of it; the way looked over goes on past it, for who stands behind. */
    @GameTest(template = "tall_tree", timeoutTicks = 100, batch = "dragon_lead")
    public static void theArrowMeetsWhatFliesACircle(GameTestHelper h) {
        double radius = 12, speed = 1.2, turn = Math.toDegrees(speed / radius);
        Vec3 from = h.absoluteVec(new Vec3(16.5, GROUND + 3, 16.5)), middle = from.add(0, 12, 0);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = GROUND; y <= GROUND + 31; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        StringBuilder missed = new StringBuilder();
        for (int point = 0; point < 8; point++) {
            double at = point * 45;
            Vec3 target = round(middle, radius, at), moves = round(middle, radius, at + turn).subtract(target);
            CompanionArrowFlight.Flight flight = CompanionArrowFlight.ahead(h.getLevel(), from, target, moves, turn);
            h.assertTrue(flight != null, "No flight to the point " + point);
            Arrow arrow = new Arrow(h.getLevel(), from.x, from.y, from.z, new ItemStack(Items.ARROW), null);
            Vec3 way = flight.aim().subtract(from);
            arrow.shoot(way.x, way.y, way.z, 3F, 0F);
            double nearest = Double.MAX_VALUE;
            for (int tick = 1; tick <= 20; tick++) {
                arrow.tick();
                nearest = Math.min(nearest, arrow.position().distanceTo(round(middle, radius, at + turn * tick)));
            }
            if (nearest > 1.5) missed.append(" point ").append(point).append(" by ").append(nearest);
            double past = flight.path().getLast().distanceTo(from) - target.distanceTo(from);
            // The walls of the arena are some blocks behind the circle, and the way ends at them.
            if (past < 2) missed.append(" point ").append(point).append(" looked over only ").append(past).append(" past it");
        }
        h.succeedIf(() -> h.assertTrue(missed.isEmpty(), "Missed:" + missed));
    }

    private static Vec3 round(Vec3 middle, double radius, double degrees) {
        return middle.add(radius * Math.cos(Math.toRadians(degrees)), 0, radius * Math.sin(Math.toRadians(degrees)));
    }

    /** On a pillar as the game builds them, after the arena is cleared. */
    private static EndCrystal crystal(GameTestHelper h) {
        BlockPos top = new BlockPos(16, GROUND + 8, 26);
        for (int y = GROUND + 1; y <= top.getY(); y++) h.setBlock(top.atY(y), y == top.getY() ? Blocks.BEDROCK : Blocks.OBSIDIAN);
        EndCrystal crystal = EntityType.END_CRYSTAL.create(h.getLevel());
        BlockPos at = h.absolutePos(top.above());
        crystal.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        h.getLevel().addFreshEntity(crystal);
        return crystal;
    }

    /** Hovering over the middle of the arena, out of its wings' reach of him. */
    private static EnderDragon dragon(GameTestHelper h) {
        Vec3 at = h.absoluteVec(new Vec3(16.5, HIGH, 16.5));
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(h.getLevel());
        dragon.moveTo(at.x, at.y, at.z, 0, 0);
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }

    private static CompanionEntity archer(GameTestHelper h, boolean on) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = GROUND; y <= GROUND + 31; y++) h.setBlock(new BlockPos(x, y, z), y == GROUND ? Blocks.END_STONE : Blocks.AIR);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, GROUND + 1, 4);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(13, GROUND + 1, 4));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, ARROWS));
        CompanionDragonArrows.setOn(companion, on);
        return companion;
    }

    private static net.minecraft.server.level.ServerPlayer player(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }

    private static int arrows(CompanionEntity companion) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(Items.ARROW)) count += companion.getItem(slot).getCount();
        return count;
    }
}
