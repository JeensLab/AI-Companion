package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionSortGroups;
import dev.aicompanion.entity.CompanionSortGroups.Group;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Issue 266: which chest each group gets, and where the chests are looked for. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSortingPlacesTests {
    /** Four places (three singles and a double one), four groups: each group has a chest of its own, the big one is not spread over two singles. */
    @GameTest(template = "empty")
    public static void everyGroupHasItsOwnChestWhileThereAreEnough(GameTestHelper helper) {
        List<CompanionSortGroups.Chest> chests = List.of(new CompanionSortGroups.Chest(0, 1, 27, Map.of()), new CompanionSortGroups.Chest(1, 2, 27, Map.of()),
                new CompanionSortGroups.Chest(2, 3, 27, Map.of()), new CompanionSortGroups.Chest(3, 4, 54, Map.of()));
        var plan = CompanionSortingTests.plan(chests, Map.of(Group.STONE, 30.0, Group.ORE, 10.0, Group.FOOD, 5.0, Group.GEAR, 3.0));
        Set<Integer> seen = new HashSet<>();
        for (Group group : List.of(Group.STONE, Group.ORE, Group.FOOD, Group.GEAR)) {
            helper.assertTrue(plan.get(group) != null && plan.get(group).size() == 1 && seen.add(plan.get(group).getFirst()), "The groups share a chest though there are four: " + plan);
        }
        helper.succeed();
    }

    /** The player's picture: three chests and a double one, mixed things (30 cells of stone, ore, bread, tools): each group lies in one chest, the stone in the double one. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void threeChestsAndADoubleOneTakeFourGroupsOneEach(GameTestHelper helper) {
        CompanionEntity companion = CompanionSortingTests.setup(helper);
        Container a = CompanionSortingTests.chest(helper, 8), b = CompanionSortingTests.chest(helper, 10), c = CompanionSortingTests.chest(helper, 12);
        Container d = CompanionSortingTests.doubleChest(helper, 14, 13);
        for (int slot = 0; slot < 15; slot++) a.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        for (int slot = 15; slot < 20; slot++) a.setItem(slot, new ItemStack(Items.IRON_ORE, 64));
        for (int slot = 0; slot < 15; slot++) b.setItem(slot, new ItemStack(Items.DIRT, 64));
        for (int slot = 15; slot < 20; slot++) b.setItem(slot, new ItemStack(Items.RAW_COPPER, 64));
        for (int slot = 0; slot < 5; slot++) c.setItem(slot, new ItemStack(Items.BREAD, 64));
        for (int slot = 5; slot < 8; slot++) c.setItem(slot, new ItemStack(Items.IRON_PICKAXE));
        d.setItem(0, new ItemStack(Items.IRON_SWORD));
        Container[] chests = {a, b, c, d}; java.util.Map<Item, Integer> before = CompanionSortingTests.totals(companion, chests);
        companion.startWork("sort_chests", "", 1);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.hasActiveWorkOrder() && companion.didLastTaskSucceed(), companion.getLastTaskResult());
            helper.assertTrue(CompanionSortingTests.totals(companion, chests).equals(before), "Items lost or doubled");
            for (Group group : List.of(Group.STONE, Group.ORE, Group.FOOD, Group.GEAR)) helper.assertTrue(CompanionSortingTests.chestsHolding(chests, group) == 1, group + " is in " + CompanionSortingTests.chestsHolding(chests, group) + " chests: " + companion.getLastTaskResult());
        });
    }

    /** The refusal is about the chests, and a sorting does not touch the travelling bench: it stays in the world and in his list for the next real order. */
    @GameTest(template = "tall_tree", timeoutTicks = 2000)
    public static void noChestsRefusalLeavesTheBenchAlone(GameTestHelper helper) throws Exception {
        CompanionEntity companion = CompanionSortingTests.setup(helper);
        net.minecraft.core.BlockPos bench = new net.minecraft.core.BlockPos(18, 1, 17);
        helper.setBlock(bench, net.minecraft.world.level.block.Blocks.CRAFTING_TABLE);
        var benches = CompanionEntity.class.getDeclaredField("fieldBenches"); benches.setAccessible(true);
        @SuppressWarnings("unchecked") List<net.minecraft.core.BlockPos> fieldBenches = (List<net.minecraft.core.BlockPos>) benches.get(companion);
        fieldBenches.add(helper.absolutePos(bench));
        companion.startWork("sort_chests", "", 1);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.hasActiveWorkOrder(), "Still working: " + companion.getLastTaskResult());
            helper.assertTrue(companion.getLastTaskResult().equals("Рядом с тобой сундуков не вижу."), "Not the plain refusal: " + companion.getLastTaskResult());
            helper.assertTrue(helper.getBlockState(bench).is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE) && fieldBenches.contains(helper.absolutePos(bench)), "The bench was picked up by a sorting");
        });
    }

    /** The double chest is the farthest: 35 cells of stone are more than one single chest, but it is one chest of the set, and the small groups keep the singles. */
    @GameTest(template = "empty")
    public static void bigGroupTakesTheDoubleChestAloneEvenWhenItIsFarthest(GameTestHelper helper) {
        var plan = CompanionSortingTests.plan(sized(27, 27, 27, 54), Map.of(Group.STONE, 35.0, Group.ORE, 10.0, Group.FOOD, 5.0, Group.GEAR, 3.0));
        helper.assertTrue(plan.get(Group.STONE).equals(List.of(3)), "Stone is not alone in the double chest: " + plan);
        distinct(helper, plan);
        helper.succeed();
    }

    /** 100 cells of stone take both doubles, not three singles with the rest spilling into a small group's chest. */
    @GameTest(template = "empty")
    public static void hugeGroupTakesTheBiggestChestsFirst(GameTestHelper helper) {
        var plan = CompanionSortingTests.plan(sized(27, 27, 27, 27, 54, 54), Map.of(Group.STONE, 100.0, Group.ORE, 5.0, Group.FOOD, 5.0, Group.GEAR, 5.0));
        helper.assertTrue(Set.copyOf(plan.get(Group.STONE)).equals(Set.of(4, 5)), "Stone is not in the two doubles: " + plan);
        distinct(helper, plan);
        helper.succeed();
    }

    private static List<CompanionSortGroups.Chest> sized(int... sizes) {
        List<CompanionSortGroups.Chest> chests = new java.util.ArrayList<>();
        for (int i = 0; i < sizes.length; i++) chests.add(new CompanionSortGroups.Chest(i, i + 1, sizes[i], Map.of()));
        return chests;
    }

    private static void distinct(GameTestHelper helper, Map<Group, List<Integer>> plan) {
        Set<Integer> seen = new HashSet<>();
        for (var entry : plan.entrySet()) for (int chest : entry.getValue()) helper.assertTrue(seen.add(chest), "A chest is shared: " + plan);
    }
}
