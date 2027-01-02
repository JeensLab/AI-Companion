package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** With the goal of the dragon unfinished and no arrows to spare, a plain foe on foot met safely gets the sword; anything else the bow, as ever. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionArrowSavingTests {
    private static final int GROUND = 5;

    @AfterBatch(batch = "arrow_saving")
    public static void afterArrowSaving(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "arrow_saving")
    public static void aZombieGetsTheSwordWhileArrowsAreKept(GameTestHelper h) { swordOnly(h, still(h, EntityType.HUSK, 16, 1, 18), 32); }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "arrow_saving")
    public static void aPiglinWithASwordGetsTheSword(GameTestHelper h) {
        Piglin piglin = still(h, EntityType.PIGLIN, 16, 1, 18);
        piglin.setImmuneToZombification(true);
        piglin.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLDEN_SWORD));
        swordOnly(h, piglin, 32);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "arrow_saving")
    public static void aHoglinGetsTheSword(GameTestHelper h) {
        Hoglin hoglin = still(h, EntityType.HOGLIN, 16, 1, 18);
        hoglin.setImmuneToZombification(true);
        swordOnly(h, hoglin, 32);
    }

    /**
     * A hoglin that fights back, on open ground: the blade meets it and he stands. Thrown up by it or by him, it is off his level and
     * nothing is known of the way, so an arrow may go then: how many is not asked.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "arrow_saving")
    public static void aHoglinThatFightsBackIsMetWithTheSword(GameTestHelper h) {
        ground(h);
        Hoglin hoglin = h.spawn(EntityType.HOGLIN, 16, GROUND + 1, 18);
        hoglin.setImmuneToZombification(true);
        CompanionEntity c = saving(h, 16, 10, 32);
        hoglin.setTarget(c);
        c.setTarget(hoglin);
        boolean[] blade = {false};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Dead");
            blade[0] |= c.getMainHandItem().is(Items.IRON_SWORD) && hoglin.getLastHurtByMob() == c;
        });
        h.succeedWhen(() -> {
            h.assertTrue(!hoglin.isAlive(), "The hoglin lives with " + hoglin.getHealth() + ", he has " + c.getHealth());
            h.assertTrue(blade[0], "The sword never met it");
        });
    }

    /** Beside lava a blow knocks into it: the bow stays, as it is with arrows to spare. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void aHoglinBesideLavaIsStillShot(GameTestHelper h) {
        Hoglin hoglin = still(h, EntityType.HOGLIN, 16, 1, 20);
        hoglin.setImmuneToZombification(true);
        for (int z = 18; z <= 22; z++) h.setBlock(new BlockPos(19, GROUND, z), Blocks.LAVA);
        shot(h, hoglin, 32);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void aGhastIsStillShot(GameTestHelper h) { shot(h, still(h, EntityType.GHAST, 16, 8, 24), 32); }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void aCreeperIsStillShot(GameTestHelper h) { shot(h, still(h, EntityType.CREEPER, 16, 1, 20), 32); }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void aBlazeInTheAirIsStillShot(GameTestHelper h) { shot(h, still(h, EntityType.BLAZE, 16, 3, 20), 32); }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void aSkeletonIsStillShot(GameTestHelper h) {
        Mob skeleton = still(h, EntityType.SKELETON, 16, 1, 20);
        skeleton.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        shot(h, skeleton, 32);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void aPiglinWithACrossbowIsStillShot(GameTestHelper h) {
        Piglin piglin = still(h, EntityType.PIGLIN, 16, 1, 20);
        piglin.setImmuneToZombification(true);
        piglin.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        shot(h, piglin, 32);
    }

    /** Over a trench of lava the sword does not get to it: the bow, and no walk into the lava. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void aPiglinOverLavaIsStillShot(GameTestHelper h) {
        Piglin piglin = still(h, EntityType.PIGLIN, 16, 1, 20);
        piglin.setImmuneToZombification(true);
        piglin.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLDEN_SWORD));
        for (int x = 1; x <= 30; x++) for (int z = 13; z <= 15; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.LAVA);
        CompanionEntity c = shot(h, piglin, 32);
        h.onEachTick(() -> h.assertTrue(!c.isInLava(), "He walked into the lava"));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void aZombieOnAPillarIsStillShot(GameTestHelper h) {
        Mob zombie = still(h, EntityType.ZOMBIE, 16, 4, 20);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(16, GROUND + y, 20), Blocks.BEDROCK);
        shot(h, zombie, 32);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void woundedHeStillShoots(GameTestHelper h) {
        CompanionEntity c = shot(h, still(h, EntityType.ZOMBIE, 16, 1, 20), 32);
        c.setHealth(c.getMaxHealth() / 2);
        // Held there: food or rest would put him above the half again.
        h.onEachTick(() -> c.setHealth(c.getMaxHealth() / 2));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void withArrowsToSpareAZombieIsShot(GameTestHelper h) { shot(h, still(h, EntityType.ZOMBIE, 16, 1, 20), 65); }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void withNoSwordAZombieIsShot(GameTestHelper h) {
        CompanionEntity c = shot(h, still(h, EntityType.ZOMBIE, 16, 1, 20), 32);
        c.setItem(2, ItemStack.EMPTY);
    }

    /** The goal cancelled, nothing is kept. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void withTheGoalCancelledAZombieIsShot(GameTestHelper h) {
        CompanionEntity c = shot(h, still(h, EntityType.ZOMBIE, 16, 1, 20), 32);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        h.assertTrue(CompanionAgenda.cancel(owner, c).success(), "The goal was not cancelled");
        c.setTarget((Mob) h.getLevel().getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(16), mob -> mob.getType() == EntityType.ZOMBIE).getFirst());
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "arrow_saving")
    public static void withSixtyFourArrowsAZombieGetsTheSword(GameTestHelper h) { swordOnly(h, still(h, EntityType.HUSK, 16, 1, 18), 64); }

    /** The danger weighed and too much for him: he shoots at it with a full enough quiver, as ever, and does not run with it. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void aHoglinAndPiglinsInDangerAreShot(GameTestHelper h) { weighed(h, 3); }

    /** Two foes only, and they outweigh him: the danger alone is enough for the bow. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void aHoglinAndAPiglinThatOutweighHimAreShot(GameTestHelper h) {
        CompanionEntity c = weighed(h, 1);
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) c.setItemSlot(slot, ItemStack.EMPTY);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void threeZombiesAreShot(GameTestHelper h) {
        Mob zombie = still(h, EntityType.HUSK, 16, 1, 20);
        for (int x : new int[] {13, 19}) quiet(h.spawn(EntityType.HUSK, x, GROUND + 1, 20));
        shot(h, zombie, 32);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void onANarrowBridgeOverLavaAZombieIsShot(GameTestHelper h) { bridge(h, 0); }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void onABridgeThreeWideOverLavaAZombieIsShot(GameTestHelper h) { bridge(h, 1); }

    /** A ledge eight blocks up: a blow knocks him or the hoglin off it. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void onALedgeEightUpAHoglinIsShot(GameTestHelper h) {
        ground(h);
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 22; z++) h.setBlock(new BlockPos(x, GROUND + 8, z), Blocks.BEDROCK);
        Hoglin hoglin = quiet(h.spawn(EntityType.HOGLIN, 16, GROUND + 9, 20));
        hoglin.setImmuneToZombification(true);
        CompanionEntity c = saving(h, new BlockPos(16, GROUND + 9, 8), new BlockPos(13, GROUND + 9, 8), 32);
        c.setTarget(hoglin);
        h.succeedWhen(() -> h.assertTrue(count(c, Items.ARROW) < 32, "No arrow left the bag; in hand " + c.getMainHandItem()));
    }

    /** A creeper in sight off to the side: the bow for the husk too. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void withACreeperAboutAZombieIsShot(GameTestHelper h) {
        Mob zombie = still(h, EntityType.HUSK, 16, 1, 20);
        quiet(h.spawn(EntityType.CREEPER, 6, GROUND + 1, 20));
        CompanionEntity c = saving(h, 16, 8, 32);
        c.setTarget(zombie);
        boolean[] shot = {false};
        h.onEachTick(() -> {
            if (zombie.isAlive() && c.getTarget() != zombie) c.setTarget(zombie);
            shot[0] |= zombie.getLastDamageSource() != null && zombie.getLastDamageSource().getDirectEntity() instanceof net.minecraft.world.entity.projectile.AbstractArrow;
        });
        h.succeedWhen(() -> h.assertTrue(shot[0], "No arrow in the husk; in hand " + c.getMainHandItem()));
    }

    /** «Отложи цель»: nothing is kept. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "arrow_saving")
    public static void withTheGoalDeferredAZombieIsShot(GameTestHelper h) {
        CompanionEntity c = shot(h, still(h, EntityType.HUSK, 16, 1, 20), 32);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var target = c.getTarget();
        h.assertTrue(CompanionAgenda.defer(owner, c).success(), "The goal was not deferred");
        c.setTarget(target);
    }

    /** On a mine trip the bow stays as ever, the dragon's arrows or not: a zombie down under his step is shot. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = CompanionMineArena.TIMEOUT)
    public static void aZombieFarUnderHisStepIsShotWithTheDragonGoalOpen(GameTestHelper h) {
        CompanionMineArena.mountain(h);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        c.setItem(7, new ItemStack(Items.BOW));
        c.setItem(8, new ItemStack(Items.ARROW, 16));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1).success(), "Goal not taken");
        CompanionEvents.executeAction(owner, "wait", "", 1);
        List<BlockPos> stairs = CompanionMineArena.carveMine(h, c, 0);
        BlockPos top = stairs.get(4);
        CompanionMineFightTests.cavernUnderTheBridge(h, c, stairs);
        // A floor five under his step, its far end past the bow's start range.
        for (int dx = 1; dx < 5; dx++) for (int dz = 0; dz <= 1; dz++) h.getLevel().setBlock(top.offset(-dx, -6, dz), Blocks.STONE.defaultBlockState(), 2 | 16);
        var zombie = CompanionMineFightTests.still(CompanionMineFightTests.zombie(h, top.offset(-4, -5, 0)));
        CompanionMineArena.start(h, c, 1);
        h.onEachTick(() -> {
            zombie.setTarget(c);
            if (c.getTarget() == null && zombie.isAlive() && c.distanceTo(zombie) < 12) c.setTarget(zombie);
            if (count(c, Items.ARROW) < 16) h.succeed();
        });
    }

    private static CompanionEntity weighed(GameTestHelper h, int piglins) {
        Hoglin hoglin = still(h, EntityType.HOGLIN, 16, 1, 20);
        hoglin.setImmuneToZombification(true);
        List<Piglin> pack = new java.util.ArrayList<>();
        for (int i = 0; i < piglins; i++) {
            Piglin piglin = quiet(h.spawn(EntityType.PIGLIN, 13 + 3 * i, GROUND + 1, 22));
            piglin.setImmuneToZombification(true);
            piglin.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLDEN_SWORD));
            pack.add(piglin);
        }
        CompanionEntity c = shot(h, hoglin, 32);
        CompanionDanger.configure(c, true);
        // Set on him, as a piglin is by its memory: one that goes for nobody is no foe of his and weighs nothing.
        for (Piglin piglin : pack) piglin.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, c);
        h.onEachTick(() -> {
            if (c.getTarget() == null) c.setTarget(hoglin);
        });
        return c;
    }

    /** A bridge of {@code half} blocks either side of the middle, lava five below it. */
    private static void bridge(GameTestHelper h, int half) {
        ground(h);
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 30; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.LAVA);
        for (int x = 16 - half; x <= 16 + half; x++) for (int z = 3; z <= 24; z++) h.setBlock(new BlockPos(x, GROUND + 5, z), Blocks.BEDROCK);
        Mob zombie = quiet(h.spawn(EntityType.HUSK, 16, GROUND + 6, 20));
        CompanionEntity c = saving(h, new BlockPos(16, GROUND + 6, 8), new BlockPos(16, GROUND + 6, 5), 32);
        c.setTarget(zombie);
        h.succeedWhen(() -> h.assertTrue(count(c, Items.ARROW) < 32, "No arrow left the bag; in hand " + c.getMainHandItem()));
    }

    private static void swordOnly(GameTestHelper h, Mob foe, int arrows) {
        CompanionEntity c = saving(h, 16, 8, arrows);
        c.setTarget(foe);
        // Struck by him and with no arrow gone: the sun or a fall is no proof.
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.ARROW) == arrows, "Arrows spent: " + (arrows - count(c, Items.ARROW)));
            h.assertTrue(foe.getLastHurtByMob() == c, "The sword has not reached it; in hand " + c.getMainHandItem() + ", he at " + c.position());
        });
    }

    private static CompanionEntity shot(GameTestHelper h, Mob foe, int arrows) {
        CompanionEntity c = saving(h, 16, 8, arrows);
        c.setTarget(foe);
        h.succeedWhen(() -> h.assertTrue(count(c, Items.ARROW) < arrows, "No arrow left the bag; in hand " + c.getMainHandItem() + ", target " + c.getTarget()));
        return c;
    }

    /** A mob standing still on the ground of the arena, which is laid before it. */
    private static <T extends Mob> T still(GameTestHelper h, EntityType<T> kind, int x, int up, int z) {
        ground(h);
        return quiet(h.spawn(kind, x, GROUND + up, z));
    }

    private static <T extends Mob> T quiet(T mob) {
        mob.setNoAi(true);
        mob.setNoGravity(true);
        return mob;
    }

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 16; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            h.setBlock(new BlockPos(x, y, z), y <= GROUND || border ? Blocks.BEDROCK : Blocks.AIR);
        }
    }

    /** He with bow, sword, armour and arrows, his player beside him, the goal of the dragon taken and held by «жди»: unfinished, and taking no step. */
    private static CompanionEntity saving(GameTestHelper h, int x, int z, int arrows) {
        return saving(h, new BlockPos(x, GROUND + 1, z), new BlockPos(x - 3, GROUND + 1, z), arrows);
    }

    private static CompanionEntity saving(GameTestHelper h, BlockPos at, BlockPos player, int arrows) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at.getX(), at.getY(), at.getZ());
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(player);
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16);
        c.setItem(0, new ItemStack(Items.BOW));
        c.setItem(1, new ItemStack(Items.ARROW, Math.min(arrows, 64)));
        c.setItem(2, new ItemStack(Items.IRON_SWORD));
        if (arrows > 64) c.setItem(3, new ItemStack(Items.ARROW, arrows - 64));
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        var taken = CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1);
        h.assertTrue(taken.success(), "Goal not taken: " + taken.message());
        CompanionEvents.executeAction(owner, "wait", "", 1);
        return c;
    }

    private static int count(CompanionEntity c, net.minecraft.world.item.Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
