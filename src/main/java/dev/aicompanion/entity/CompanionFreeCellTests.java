package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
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
    /** Game log of 26.12, 11:09: the mine ended «добытое некуда класть» with a worn wooden axe beside the stone one. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theMineThrowsOutAnOutdatedToolForOre(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.COAL, 64));
        c.setItem(0, new ItemStack(Items.WOODEN_AXE));
        c.setItem(1, new ItemStack(Items.STONE_AXE));
        h.assertTrue(new CompanionExpeditionDig(c.work).makeRoom(h.getLevel()) && c.getItem(0).isEmpty(), "No cell for the ore");
        h.assertTrue(!new CompanionExpeditionDig(c.work).makeRoom(h.getLevel()) && c.getItem(1).is(Items.STONE_AXE), "Coal or the good axe went");
        h.succeed();
    }

    /** The mine's throw with the setting off spares nothing for the marks, as before; with it on the marked bones stay. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void switchedOffTheMineThrowsAsBefore(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        CompoundTag kinds = new CompoundTag();
        kinds.putInt("minecraft:bone", 2);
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
        CompoundTag kinds = new CompoundTag();
        kinds.putInt("minecraft:bone", 2);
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

    /**
     * The full run of 30.12: twenty-seven cells with a bit of everything, the rubble in five of them 66 blocks in all, and the hunt stopped the goal.
     * Seeds and gunpowder go first, then the smallest heaps of rock, half the seal reserve stays; in the mine all of it does.
     */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void bitsOfRockAndSeedsGoBeforeAnOrderStops(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.IRON_AXE));
        List<ItemStack> rock = List.of(new ItemStack(Items.DIRT, 25), new ItemStack(Items.DIORITE, 5), new ItemStack(Items.ANDESITE, 15),
                new ItemStack(Items.COBBLED_DEEPSLATE, 12), new ItemStack(Items.TUFF, 9));
        for (int i = 0; i < rock.size(); i++) c.setItem(i, rock.get(i));
        c.setItem(5, new ItemStack(Items.GUNPOWDER, 5));
        c.setItem(6, new ItemStack(Items.WHEAT_SEEDS));
        List<ItemStack> meat = List.of(new ItemStack(Items.PORKCHOP));
        java.util.function.Predicate<net.minecraft.world.item.Item> has = kind -> c.companionInventory.stream().anyMatch(stack -> stack.is(kind));
        java.util.function.Consumer<net.minecraft.world.item.Item> goes = kind -> {
            h.assertTrue(c.freeCell.forDrops(meat) && !has.test(kind), "No cell for the meat, or something other than " + kind + " went: " + c.companionInventory);
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) c.setItem(slot, new ItemStack(Items.IRON_AXE));
        };
        goes.accept(Items.GUNPOWDER);
        goes.accept(Items.WHEAT_SEEDS);
        c.work.job = CompanionWork.Job.EXPEDITION;
        h.assertTrue(!c.freeCell.forDrops(meat), "The mine lost its seals: " + c.companionInventory);
        c.work.job = null;
        goes.accept(Items.DIORITE);
        goes.accept(Items.TUFF);
        goes.accept(Items.COBBLED_DEEPSLATE);
        h.assertTrue(!c.freeCell.forDrops(meat) && has.test(Items.DIRT) && has.test(Items.ANDESITE), "The last seals went: " + c.companionInventory);
        h.succeed();
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        h.setBlock(new BlockPos(8, 0, 8), Blocks.BEDROCK);
        return h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
    }
}
