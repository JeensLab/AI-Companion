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

    /** Game log of 02.01, 05:00: the Nether's growth held the last cells, and neither the eyes nor «выброси мусор» found anything spare. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theNetherLitterMakesRoomForTheEyes(GameTestHelper h) {
        CompanionEntity c = netherBag(h);
        h.assertTrue(c.freeCell.forCraft("minecraft:ender_eye", 12, false), "No room for the eyes: " + c.companionInventory);
        h.assertTrue(CompanionCrafting.plan(h.getLevel(), c.companionInventory, "minecraft:ender_eye", 12, false).success(), "The eyes still do not fit: " + c.companionInventory);
        h.assertTrue(count(c, Items.ENDER_PEARL) == 13 && count(c, Items.BLAZE_POWDER) == 14 && count(c, Items.BLAZE_ROD) == 11, "The goal's things went: " + c.companionInventory);
        h.succeed();
    }

    /** The drop of a hunt with no cell for it: one heap of litter goes. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theNetherLitterMakesRoomForTheDrop(GameTestHelper h) {
        CompanionEntity c = netherBag(h);
        c.setItem(3, new ItemStack(Items.OBSIDIAN, 10));
        int cells = c.freeCell.free();
        h.assertTrue(c.freeCell.forDrops(List.of(new ItemStack(Items.ENDER_PEARL))) && c.freeCell.free() == cells + 1, "No cell for the pearl: " + c.companionInventory);
        h.succeed();
    }

    /**
     * «Выброси мусор»: the litter, the leather and the raw meat over the food reserve; what the goal needs, the food up to the reserve
     * and what the player gave stay.
     */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void spareThingsAreTheLitterTheLeatherAndTheMeatOverTheReserve(GameTestHelper h) {
        CompanionEntity c = netherBag(h);
        var done = CompanionThrowOut.order(c, CompanionThrowOut.SPARE, 0, false);
        h.assertTrue(done.success(), done.message());
        for (var gone : List.of(Items.WARPED_NYLIUM, Items.WARPED_ROOTS, Items.CRIMSON_ROOTS, Items.NETHER_WART_BLOCK, Items.LEATHER, Items.CHICKEN))
            h.assertTrue(count(c, gone) == 0, "Kept " + gone + ": " + c.companionInventory);
        h.assertTrue(count(c, Items.PORKCHOP) == 16 && count(c, Items.COOKED_MUTTON) == 9 && count(c, Items.COOKED_CHICKEN) == 7, "Food under the reserve went: " + c.companionInventory);
        h.assertTrue(count(c, Items.BOW) == 2 && count(c, Items.ARROW) == 14 && count(c, Items.FLINT) == 4 && count(c, Items.FEATHER) == 1
                && count(c, Items.ENDER_PEARL) == 13 && count(c, Items.BLAZE_ROD) == 11, "The goal's things went: " + c.companionInventory);
        h.succeed();
    }

    /** What the player had him bring stays, and so does what the hunt under way is after. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void orderedLeatherAndTheHuntsOwnLootStay(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.IRON_AXE));
        c.setItem(0, new ItemStack(Items.LEATHER, 3));
        c.work.job = CompanionWork.Job.GAME;
        c.work.game = CompanionGame.Kind.COW;
        h.assertTrue(!c.freeCell.forDrops(List.of(new ItemStack(Items.BEEF))) && count(c, Items.LEATHER) == 3, "The hunted leather went: " + c.companionInventory);
        c.work.job = null;
        c.freeCell.gave(Items.LEATHER, 3);
        h.assertTrue(!c.freeCell.forDrops(List.of(new ItemStack(Items.BEEF))) && count(c, Items.LEATHER) == 3, "The given leather went: " + c.companionInventory);
        h.succeed();
    }

    /** A hunt for the eyes rests a minute on a full bag: the reason is said once while the bag stays full, and again once there was room. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theFullBagOfARestedStepIsSaidOnce(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        axes(c);
        var goal = new CompanionAgendaData.Goal(java.util.UUID.randomUUID(), "defeat_ender_dragon", 0);
        var hunt = goal.book().milestone("prey:ender_pearl");
        int before = c.autonomyLineSerial();
        for (String why : new String[]{CompanionPicking.FULL_BAG, CompanionPicking.FULL_BAG, "рядом никого.", CompanionPicking.FULL_BAG, "Не могу сделать «Око Эндера»: в сумке нет места."})
            CompanionAgendaTogether.rests(goal, hunt, c, false, why);
        h.assertTrue(c.autonomyLineSerial() == before + 1, "Said " + (c.autonomyLineSerial() - before) + " times with the bag full all along");
        c.setItem(0, ItemStack.EMPTY);
        CompanionAgendaTogether.rests(goal, hunt, c, true, "добыл 1 из 12.");
        c.setItem(0, new ItemStack(Items.IRON_AXE));
        CompanionAgendaTogether.rests(goal, hunt, c, false, CompanionPicking.FULL_BAG);
        h.assertTrue(c.autonomyLineSerial() == before + 2, "Not said again after there was room: " + (c.autonomyLineSerial() - before));
        h.assertTrue(CompanionAgendaWaits.fullBag(CompanionPicking.FULL_BAG), "«Сумка забита» is no full bag to the goal");
        h.succeed();
    }

    /** Raw chicken is no meal of his: it goes first, and the beef, which is all he has to eat, stays. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void rawChickenGoesBeforeTheBeef(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        axes(c);
        c.setItem(3, new ItemStack(Items.BEEF, 20));
        c.setItem(10, new ItemStack(Items.CHICKEN, 40));
        h.assertTrue(c.freeCell.forDrops(List.of(new ItemStack(Items.ENDER_PEARL))), "No cell for the pearl: " + c.companionInventory);
        h.assertTrue(count(c, Items.CHICKEN) == 0 && count(c, Items.BEEF) == 20, "Not the chicken went: " + c.companionInventory);
        h.succeed();
    }

    /** The goal's food stage wants cooked meat: carrots over the reserve do not make the meat to be cooked spare, or he would hunt it again. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void carrotsDoNotMakeTheMeatToBeCookedSpare(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        axes(c);
        c.setItem(0, new ItemStack(Items.CARROT, 40));
        c.setItem(1, new ItemStack(Items.BEEF, 10));
        c.setItem(2, new ItemStack(Items.PORKCHOP, 10));
        h.assertTrue(!c.freeCell.forDrops(List.of(new ItemStack(Items.ENDER_PEARL))), "Meat went: " + c.companionInventory);
        h.succeed();
    }

    /** What a hunt for food brought is not the player's: it may go like any spare thing. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theLootOfAFoodHuntIsNotMarked(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        hunted(c, "food");
        h.assertTrue(c.freeCell.spareNow(h.getLevel()).contains(0), "The leather of the food hunt is held: " + c.companionInventory);
        h.succeed();
    }

    /** The loot of a hunt for a named kind is not thrown out, yet goes into a chest with the rest. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theLootOfANamedHuntStaysButCanBeStored(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        hunted(c, "cow");
        h.assertTrue(c.freeCell.spareNow(h.getLevel()).isEmpty(), "The hunted leather is spare: " + c.companionInventory);
        int[] keeps = new int[c.getContainerSize()];
        CompanionHaulHome.keepForPlayer(c, keeps, true);
        h.assertTrue(keeps[0] == 0, "Held back from the chest: " + keeps[0]);
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        c.readAdditionalSaveData(saved);
        CompanionHaulHome.keepForPlayer(c, keeps, true);
        h.assertTrue(keeps[0] == 0 && c.freeCell.spareNow(h.getLevel()).isEmpty(), "Lost over a reload: " + keeps[0]);
        h.succeed();
    }

    /** While he is getting a thing, what its recipes are made of is not spare. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theMakingsOfWhatIsBeingGotStay(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        axes(c);
        c.setItem(0, new ItemStack(Items.LEATHER, 5));
        c.beginObtain("minecraft:leather_chestplate", true, false);
        h.assertTrue(!c.freeCell.forDrops(List.of(new ItemStack(Items.ENDER_PEARL))), "The leather of the chestplate went: " + c.companionInventory);
        c.endObtain("minecraft:leather_chestplate");
        h.assertTrue(c.freeCell.forDrops(List.of(new ItemStack(Items.ENDER_PEARL))), "Kept after the order: " + c.companionInventory);
        h.succeed();
    }

    private static void axes(CompanionEntity c) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.IRON_AXE));
    }

    /** The player's hunt, over: three leather came of it into a bag with no cell left. */
    private static void hunted(CompanionEntity c, String game) {
        axes(c);
        c.setItem(0, ItemStack.EMPTY);
        c.work.job = CompanionWork.Job.GAME;
        c.freeCell.dispatched(false, "hunt_animals", game, true);
        c.setItem(0, new ItemStack(Items.LEATHER, 3));
        c.work.job = null;
        c.freeCell.tick();
    }

    /** The bag of the log, all 27 cells taken; the pearls and the powder are over the eyes to be made, so that no cell empties by itself. */
    private static CompanionEntity netherBag(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        List<ItemStack> bag = List.of(new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.COOKED_MUTTON, 9), new ItemStack(Items.BLAZE_ROD, 11),
                new ItemStack(Items.ENDER_PEARL, 13), new ItemStack(Items.BOW), new ItemStack(Items.STONE_AXE), new ItemStack(Items.LEATHER, 4),
                new ItemStack(Items.BOW), new ItemStack(Items.WARPED_NYLIUM, 14), new ItemStack(Items.OMINOUS_BOTTLE), new ItemStack(Items.STONE_SHOVEL),
                new ItemStack(Items.ARROW, 14), new ItemStack(Items.BLAZE_POWDER, 14), new ItemStack(Items.WARPED_ROOTS, 4), new ItemStack(Items.PORKCHOP, 16),
                new ItemStack(Items.RAW_IRON, 6), new ItemStack(Items.STRING, 6), new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.CRIMSON_ROOTS),
                new ItemStack(Items.FLINT_AND_STEEL), new ItemStack(Items.FEATHER), new ItemStack(Items.COAL, 12), new ItemStack(Items.NETHER_WART_BLOCK, 4),
                new ItemStack(Items.CHICKEN, 10), new ItemStack(Items.IRON_INGOT), new ItemStack(Items.COOKED_CHICKEN, 7), new ItemStack(Items.FLINT, 4));
        for (int slot = 0; slot < bag.size(); slot++) c.setItem(slot, bag.get(slot));
        return c;
    }

    private static int count(CompanionEntity c, net.minecraft.world.item.Item item) {
        int count = 0;
        for (ItemStack stack : c.companionInventory) if (stack.is(item)) count += stack.getCount();
        return count;
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        h.setBlock(new BlockPos(8, 0, 8), Blocks.BEDROCK);
        return h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
    }
}
