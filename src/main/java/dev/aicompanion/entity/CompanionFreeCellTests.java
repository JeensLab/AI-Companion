package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** #270: the parts of the full bag that no order reaches in a small arena: the mine's own throw, and the house. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFreeCellTests {
    /** The mine's throw with the setting off spares nothing for the marks, as before; with it on the marked bones stay. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void switchedOffTheMineThrowsAsBefore(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        ListTag kinds = new ListTag();
        kinds.add(StringTag.valueOf("minecraft:bone"));
        saved.put("OrderedItems", kinds);
        c.readAdditionalSaveData(saved);
        c.setItem(0, new ItemStack(Items.BONE, 2));
        h.assertTrue(!CompanionExpeditionDig.tossSpare(c, h.getLevel()), "The marked bones were thrown out");
        CompanionFreeCell.setOn(c, false);
        h.assertTrue(CompanionExpeditionDig.tossSpare(c, h.getLevel()) && c.getItem(0).isEmpty(), "Switched off, the bones were kept");
        h.succeed();
    }

    /** Once none of a marked kind is left when something is to be thrown, the mark is gone. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theMarkGoesWithTheLastOfTheKind(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        ListTag kinds = new ListTag();
        kinds.add(StringTag.valueOf("minecraft:bone"));
        saved.put("OrderedItems", kinds);
        c.readAdditionalSaveData(saved);
        h.assertTrue(!CompanionExpeditionDig.tossSpare(c, h.getLevel()), "There was nothing to throw");
        c.setItem(0, new ItemStack(Items.BONE, 2));
        h.assertTrue(CompanionExpeditionDig.tossSpare(c, h.getLevel()), "Still marked with none carried in between");
        h.succeed();
    }

    /** While a house is being built nothing is thrown out: its template wants blocks of the spare kinds. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void nothingIsThrownOutWhileAHouseGoesUp(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.DIRT, 64));
        c.work.job = CompanionWork.Job.HOUSE;
        h.assertTrue(!c.freeCell.forDrops(List.of(new ItemStack(Items.OAK_LOG))) && !c.freeCell.canFree(), "A block of the house was thrown out");
        c.work.job = null;
        h.assertTrue(c.freeCell.forDrops(List.of(new ItemStack(Items.OAK_LOG))), "No cell out of a bag of dirt");
        h.succeed();
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        h.setBlock(new BlockPos(8, 0, 8), Blocks.BEDROCK);
        return h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
    }
}
