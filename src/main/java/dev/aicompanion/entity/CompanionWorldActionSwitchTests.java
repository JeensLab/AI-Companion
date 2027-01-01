package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The switches of the world-work mechanics: off, their work is refused or not started, and the companion stays as he was. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWorldActionSwitchTests {
    private static final int GROUND = 1;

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
        h.assertTrue(c.batches().collectRefusal("1").contains("выключена"), "A switched-off batch collection was not refused");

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
        CompanionEating.setOn(c, false);
        c.setHealth(5);
        c.setItem(0, new ItemStack(Items.BREAD, 2));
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
        c.setHealth(10);
        Blaze blaze = h.spawn(EntityType.BLAZE, 8, GROUND + 7, 14);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        CompanionCover cover = new CompanionCover(c, new CompanionExtinguish(c));
        boolean[] shot = {false};
        h.onEachTick(() -> {
            if (shot[0]) return;
            shot[0] = true;
            var fireball = new SmallFireball(h.getLevel(), blaze, Vec3.ZERO);
            c.hurt(h.getLevel().damageSources().fireball(fireball, blaze), 1);
            CompanionWaterBucket.setCover(c, false);
            h.runAfterDelay(5, () -> {
                h.assertFalse(cover.canUse(), "Cover started with the switch off");
                h.succeed();
            });
        });
    }

    /** The End crystals off: their reflex asks for no crystal at all. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void switchedOffDragonCrystalsAreNotWanted(GameTestHelper h) {
        CompanionEntity c = companion(h);
        CompanionEndCrystals.setOn(c, false);
        h.assertFalse(c.endCrystals.wanted(), "A crystal was wanted with the switch off");
        h.assertFalse(CompanionEndCrystals.shooting(c), "He was shooting with the crystals switched off");
        h.succeed();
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
