package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The bow as a player has it: real arrows from the bag, wear on the bow, a sword for what comes close, and no arrow past someone
 * who is no enemy. The targets stand still on a pillar across open ground, so what kills them can only be an arrow.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBowTests {
    private static final int GROUND = 5;

    @AfterBatch(batch = "bow")
    public static void afterBow(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** A zombie out of reach on a pillar: arrows kill it, each one gone from the bag, the bow worn, and an arrow lies there to be picked up. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "bow")
    public static void aZombieOutOfReachIsShot(GameTestHelper h) {
        ground(h);
        Zombie zombie = onPillar(h, 16, 24);
        CompanionEntity companion = spawn(h, 16, 8);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 16));
        companion.setTarget(zombie);
        h.succeedWhen(() -> {
            h.assertTrue(!zombie.isAlive(), "Alive with " + zombie.getHealth() + ", arrows left " + count(companion, Items.ARROW));
            h.assertTrue(count(companion, Items.ARROW) < 16, "He killed it with no arrow spent");
            h.assertTrue(companion.getMainHandItem().is(Items.BOW) && companion.getMainHandItem().getDamageValue() == 16 - count(companion, Items.ARROW),
                    "Wear " + companion.getMainHandItem().getDamageValue() + " for " + (16 - count(companion, Items.ARROW)) + " arrows");
            h.assertTrue(arrows(h).stream().allMatch(arrow -> arrow.pickup == AbstractArrow.Pickup.ALLOWED), "An arrow that cannot be picked up");
        });
    }

    /** An enderman takes no arrow: it teleports away from every one (EnderMan.hurt). So it gets the sword, even from afar. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void anEndermanGetsTheSwordNotArrows(GameTestHelper h) {
        ground(h);
        EnderMan enderman = h.spawn(EntityType.ENDERMAN, 16, GROUND + 1, 18);
        enderman.setNoAi(true);
        CompanionEntity companion = spawn(h, 16, 8);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 16));
        companion.setItem(2, new ItemStack(Items.DIAMOND_SWORD));
        enderman.setTarget(companion);
        companion.setTarget(enderman);
        h.runAtTickTime(200, () -> h.succeedIf(() -> {
            h.assertTrue(count(companion, Items.ARROW) == 16, "Arrows sent at an enderman: " + (16 - count(companion, Items.ARROW)));
            h.assertTrue(enderman.getHealth() < enderman.getMaxHealth(), "The sword never reached it; in hand " + companion.getMainHandItem());
        }));
    }

    /** A bow and an empty quiver: nothing flies. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void noArrowsNoShot(GameTestHelper h) {
        ground(h);
        Zombie zombie = onPillar(h, 16, 24);
        CompanionEntity companion = spawn(h, 16, 8);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setTarget(zombie);
        h.runAtTickTime(120, () -> h.succeedIf(() -> {
            h.assertTrue(arrows(h).isEmpty(), "Something flew without an arrow");
            h.assertTrue(!companion.isUsingItem(), "He draws an empty bow");
        }));
    }

    /** The player on the line: the string stays drawn or he goes in, but no arrow leaves and the player is not hurt. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void noArrowPastThePlayer(GameTestHelper h) {
        ground(h);
        Zombie zombie = onTheGround(h, 16, 24);
        CompanionEntity companion = spawn(h, 16, 8);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        BlockPos between = h.absolutePos(new BlockPos(16, GROUND + 1, 13));
        owner.teleportTo(between.getX() + .5, between.getY(), between.getZ() + .5);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 16));
        companion.setTarget(zombie);
        h.runAtTickTime(100, () -> h.succeedIf(() -> {
            h.assertTrue(arrows(h).isEmpty() && count(companion, Items.ARROW) == 16, "An arrow left with the player on the line");
            h.assertTrue(owner.getHealth() == owner.getMaxHealth(), "The player was hurt");
        }));
    }

    /** A blaze hanging five blocks over his head: too high for the sword and nearer than the bow was taken for, so he stood under it with the sword. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void aBlazeRightOverheadIsShot(GameTestHelper h) {
        ground(h);
        var blaze = h.spawn(EntityType.BLAZE, 16, GROUND + 6, 16);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        CompanionEntity companion = spawn(h, 16, 16);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 16));
        companion.setItem(2, new ItemStack(Items.IRON_SWORD));
        companion.setTarget(blaze);
        h.succeedWhen(() -> h.assertTrue(blaze.getHealth() < blaze.getMaxHealth(), "Not one hit; arrows left " + count(companion, Items.ARROW) + ", in hand " + companion.getMainHandItem()));
    }

    /** The player right before him, less than a block off: the arrow would begin its way inside the room kept round the player, and it went into the player's back. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void noArrowIntoThePlayerRightBeforeHim(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h, 16, 8);
        Zombie zombie = onTheGround(h, 16, 24);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        BlockPos at = h.absolutePos(new BlockPos(16, GROUND + 1, 8));
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + 1.3);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 16));
        companion.setTarget(zombie);
        h.runAtTickTime(40, () -> h.succeedIf(() -> h.assertTrue(arrows(h).isEmpty() && count(companion, Items.ARROW) == 16, "An arrow left right behind the player")));
    }

    /** A cow on the line is spared the same way. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void noArrowPastACow(GameTestHelper h) {
        ground(h);
        Zombie zombie = onTheGround(h, 16, 24);
        Cow cow = h.spawn(EntityType.COW, 16, GROUND + 1, 16);
        cow.setNoAi(true);
        CompanionEntity companion = spawn(h, 16, 8);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 16));
        companion.setTarget(zombie);
        h.runAtTickTime(100, () -> h.succeedIf(() -> {
            h.assertTrue(arrows(h).isEmpty() && cow.getHealth() == cow.getMaxHealth(), "An arrow past the cow");
        }));
    }

    /** The player, his wolf or an iron golem right behind the zombie: a miss would go on into them, so no arrow leaves. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void noArrowWithThePlayerBehindTheTarget(GameTestHelper h) { noArrowWithSomeoneBehind(h, null); }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void noArrowWithHisWolfBehindTheTarget(GameTestHelper h) { noArrowWithSomeoneBehind(h, EntityType.WOLF); }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void noArrowWithAGolemBehindTheTarget(GameTestHelper h) { noArrowWithSomeoneBehind(h, EntityType.IRON_GOLEM); }

    private static void noArrowWithSomeoneBehind(GameTestHelper h, EntityType<? extends net.minecraft.world.entity.Mob> kind) {
        ground(h);
        Zombie zombie = onTheGround(h, 16, 20);
        CompanionEntity companion = spawn(h, 16, 8);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        net.minecraft.world.entity.LivingEntity behind = owner;
        if (kind == null) {
            BlockPos stand = h.absolutePos(new BlockPos(16, GROUND + 1, 24));
            owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        } else {
            var mob = h.spawn(kind, 16, GROUND + 1, 24);
            mob.setNoAi(true);
            if (mob instanceof net.minecraft.world.entity.animal.Wolf wolf) wolf.tame(owner);
            behind = mob;
        }
        var spared = behind;
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 16));
        companion.setTarget(zombie);
        // Not a draw and a wait on the spot: he is on his way to it with the blade by then.
        h.runAtTickTime(45, () -> h.assertTrue(companion.distanceTo(zombie) < 10, "He stands with the bow, " + companion.distanceTo(zombie) + " blocks from the target"));
        h.runAtTickTime(60, () -> h.succeedIf(() -> {
            h.assertTrue(arrows(h).isEmpty() && count(companion, Items.ARROW) == 16, "An arrow left with " + spared + " behind the target");
            h.assertTrue(spared.getHealth() == spared.getMaxHealth(), spared + " was hurt");
        }));
    }

    /** A golem behind a wall and a cow behind the target: no reason to put the bow down. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void heShootsWhenNobodyDearIsInTheWay(GameTestHelper h) {
        ground(h);
        for (int x : new int[]{15, 16, 17}) for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(x, GROUND + y, 23), Blocks.BEDROCK);
        Zombie zombie = onTheGround(h, 16, 20);
        CompanionEntity companion = spawn(h, 16, 8);
        h.spawn(EntityType.IRON_GOLEM, 16, GROUND + 1, 25).setNoAi(true);
        Cow cow = h.spawn(EntityType.COW, 16, GROUND + 1, 22);
        cow.setNoAi(true);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 16));
        companion.setTarget(zombie);
        h.succeedWhen(() -> h.assertTrue(count(companion, Items.ARROW) < 16, "No arrow with a golem behind a wall and a cow behind the target, target " + companion.getTarget()));
    }

    /** What stands next to him gets the sword from the bag, not an arrow. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "bow")
    public static void anEnemyAtHandGetsTheSword(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h, 16, 16);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 16));
        companion.setItem(2, new ItemStack(Items.IRON_SWORD));
        Zombie zombie = h.spawn(EntityType.ZOMBIE, 16, GROUND + 1, 18);
        zombie.setNoAi(true);
        companion.setTarget(zombie);
        h.succeedWhen(() -> {
            h.assertTrue(!zombie.isAlive(), "Alive with " + zombie.getHealth() + ", in hand " + companion.getMainHandItem());
            h.assertTrue(count(companion, Items.ARROW) == 16 && arrows(h).isEmpty(), "He shot what stood next to him");
        });
    }

    /** A ghast near the player is taken up with a bow, and left alone without one. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500, batch = "bow")
    public static void aGhastOverThePlayerIsShot(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h, 16, 8);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 32));
        Ghast ghast = h.spawn(EntityType.GHAST, 16, GROUND + 12, 16);
        ghast.setNoAi(true);
        h.succeedWhen(() -> h.assertTrue(!ghast.isAlive(), "Alive with " + ghast.getHealth() + ", target " + companion.getTarget() + ", arrows " + count(companion, Items.ARROW)));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow")
    public static void aGhastIsNoTargetWithoutABow(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h, 16, 8);
        companion.setItem(0, new ItemStack(Items.IRON_SWORD));
        Ghast ghast = h.spawn(EntityType.GHAST, 16, GROUND + 12, 16);
        ghast.setNoAi(true);
        h.runAtTickTime(120, () -> h.succeedIf(() -> h.assertTrue(companion.getTarget() == null, "Target " + companion.getTarget())));
    }

    /** Plan only: arrows come from what he can get (flint dug out of gravel, feathers off chickens, sticks); a bow wants string, which he cannot, and he says so. */
    @GameTest(template = "empty")
    public static void arrowsArePlannedABowIsRefused(GameTestHelper h) {
        var arrows = dev.aicompanion.entity.CompanionObtain.plan(h.getLevel(), java.util.List.of(), false, "minecraft:arrow", 8);
        h.assertTrue(!arrows.refused() && arrows.steps().stream().anyMatch(step -> step.type().equals("gather_loose") && step.item().equals("minecraft:flint"))
                && arrows.steps().stream().anyMatch(step -> step.type().equals("hunt_animals") && step.item().equals("minecraft:chicken"))
                && arrows.steps().getLast().type().equals("craft_item") && arrows.steps().getLast().item().equals("minecraft:arrow"), "Arrows: " + arrows);
        h.assertTrue(dev.aicompanion.entity.CompanionObtain.plan(h.getLevel(), java.util.List.of(), false, "minecraft:bow", 1).refused(), "A bow out of string he cannot get");
        h.succeed();
    }

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 16; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            h.setBlock(new BlockPos(x, y, z), y <= GROUND ? Blocks.BEDROCK : border ? Blocks.BEDROCK : Blocks.AIR);
        }
    }

    /** Three blocks up, nothing leads there; no AI, so it neither walks off nor comes down to him. */
    private static Zombie onPillar(GameTestHelper h, int x, int z) {
        for (int y = GROUND + 1; y <= GROUND + 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        Zombie zombie = h.spawn(EntityType.ZOMBIE, x, GROUND + 4, z);
        zombie.setNoAi(true);
        return zombie;
    }

    private static Zombie onTheGround(GameTestHelper h, int x, int z) {
        Zombie zombie = h.spawn(EntityType.ZOMBIE, x, GROUND + 1, z);
        zombie.setNoAi(true);
        return zombie;
    }

    private static CompanionEntity spawn(GameTestHelper h, int x, int z) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), x, GROUND + 1, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x - 3, GROUND + 1, z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        return companion;
    }

    private static java.util.List<Arrow> arrows(GameTestHelper h) {
        // Corner to corner: an arena may be turned, and the next test's arrows fly next door.
        return h.getLevel().getEntitiesOfClass(Arrow.class, new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(h.absolutePos(BlockPos.ZERO)),
                net.minecraft.world.phys.Vec3.atLowerCornerOf(h.absolutePos(new BlockPos(31, 24, 31)))));
    }

    private static int count(CompanionEntity companion, Item item) {
        int count = companion.getItemBySlot(EquipmentSlot.MAINHAND).is(item) ? companion.getItemBySlot(EquipmentSlot.MAINHAND).getCount() : 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        return count;
    }
}
