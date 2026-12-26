package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The world is left while his raw iron is in a furnace and the smelt is not parked: he knows the furnace after the load, says where it is and fetches the iron. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFurnaceReloadTests {
    private static final BlockPos FURNACE = new BlockPos(20, 1, 16);

    /** An order of his own («переплавь 2 железа») that stands at the furnace: too short to park. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aSmeltCutByLeavingTheWorldIsFetchedAfterTheLoad(GameTestHelper h) {
        reloadedAtTheFurnace(h, "smelt_items", "minecraft:raw_iron", 2);
    }

    /** The iron of a tool he makes on the way («сделай железную кирку»): smelted as a step of the craft, it never parks. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void theIronOfAToolCutByLeavingTheWorldIsFetchedAfterTheLoad(GameTestHelper h) {
        h.setBlock(new BlockPos(18, 1, 16), Blocks.CRAFTING_TABLE);
        reloadedAtTheFurnace(h, "craft_item", "minecraft:iron_pickaxe", 3);
    }

    /** {@code iron}: how much raw iron the order takes; it is given for exactly that much. */
    private static void reloadedAtTheFurnace(GameTestHelper h, String action, String item, int iron) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(FURNACE, Blocks.FURNACE);
        CompanionEntity first = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(first.getX() - 3, first.getY(), first.getZ() - 3);
        first.setOwnerId(player.getUUID()); first.setSearchRadius(16);
        player.getPersistentData().putUUID("aicompanion:canonical_companion", first.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        first.setItem(0, new ItemStack(Items.RAW_IRON, iron)); first.setItem(1, new ItemStack(Items.COAL, 2)); first.setItem(2, new ItemStack(Items.STICK, 2));
        h.assertTrue(CompanionEvents.executeAction(player, action, item, "smelt_items".equals(action) ? iron : 1).success(), "Order not accepted: " + first.getLastTaskResult());
        CompanionEntity[] oleg = {first};
        boolean[] reloaded = {false};
        h.onEachTick(() -> {
            if (reloaded[0] || !oven(h).getItem(0).is(Items.RAW_IRON)) return;
            reloaded[0] = true;
            CompoundTag saved = new CompoundTag(); first.saveWithoutId(saved);
            first.discard();
            oleg[0] = AICompanionMod.COMPANION.get().create(h.getLevel()); oleg[0].load(saved);
            h.assertTrue(h.getLevel().addFreshEntity(oleg[0]) && oleg[0].getUUID().equals(first.getUUID()), "The companion did not come back");
            String said = oleg[0].getLastTaskResult(), place = h.absolutePos(FURNACE).toShortString();
            h.assertTrue(said.startsWith("Работа прервалась выходом из мира.") && said.contains(place) && !said.contains("Вещи остались у меня"), "What he says of the cut work: " + said);
            var batches = oleg[0].batches().summaries();
            h.assertTrue(batches.size() == 1 && batches.getFirst().orphan() && batches.getFirst().note().contains(place), "The furnace is forgotten: " + batches);
        });
        h.succeedWhen(() -> {
            h.assertTrue(reloaded[0], "Nothing was put into the furnace: " + first.getLastTaskResult());
            h.assertTrue(count(oleg[0], Items.IRON_INGOT) == iron && count(oleg[0], Items.RAW_IRON) == 0 && oven(h).isEmpty(),
                    "The iron is still in the furnace: " + oleg[0].getStoredItemsSummary() + " | " + oleg[0].getLastTaskResult());
            h.assertTrue(oleg[0].batches().summaries().isEmpty(), "A batch is left behind: " + oleg[0].batches().summaries());
        });
    }

    private static Container oven(GameTestHelper h) { return (Container) h.getBlockEntity(FURNACE); }

    private static int count(CompanionEntity c, Item item) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(item)) n += c.getItem(i).getCount();
        return n;
    }
}
