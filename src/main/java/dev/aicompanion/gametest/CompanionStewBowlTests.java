package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What a player gets from a meal besides health, he gets too: the bowl from stew, the bottle from honey, the effects of a golden apple. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStewBowlTests {
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aBowlIsLeftAfterEatingStew(GameTestHelper h) {
        isLeftAfter(h, Items.MUSHROOM_STEW, Items.BOWL);
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aBottleIsLeftAfterHoney(GameTestHelper h) {
        isLeftAfter(h, Items.HONEY_BOTTLE, Items.GLASS_BOTTLE);
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aGoldenAppleGivesItsEffects(GameTestHelper h) {
        CompanionEntity companion = hungry(h, Items.GOLDEN_APPLE);
        h.succeedWhen(() -> {
            h.assertTrue(count(companion, Items.GOLDEN_APPLE) == 0, "He has not eaten the apple yet");
            h.assertTrue(companion.hasEffect(MobEffects.REGENERATION) && companion.hasEffect(MobEffects.ABSORPTION) && companion.getAbsorptionAmount() > 0,
                    "The apple gave only health: " + companion.getActiveEffects());
        });
    }

    private static CompanionEntity hungry(GameTestHelper h, Item food) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setFollowing(false);
        companion.setItem(0, new ItemStack(food, 1));
        companion.setHealth(4.0F);
        return companion;
    }

    private static void isLeftAfter(GameTestHelper h, Item food, Item left) {
        CompanionEntity companion = hungry(h, food);
        h.succeedWhen(() -> {
            h.assertTrue(count(companion, food) == 0, "He has not eaten " + food + " yet");
            int found = count(companion, left);
            for (ItemEntity item : h.getLevel().getEntitiesOfClass(ItemEntity.class, companion.getBoundingBox().inflate(4.0D)))
                if (item.getItem().is(left)) found += item.getItem().getCount();
            h.assertTrue(found == 1, "Expected " + left + " back, found " + found + ": " + companion.getStoredItemsSummary());
        });
    }

    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        return count;
    }
}
