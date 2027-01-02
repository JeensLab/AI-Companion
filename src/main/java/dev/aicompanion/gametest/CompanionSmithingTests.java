package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

/** «Улучши броню до незерита» and «сделай незеритовый нагрудник»: diamond things made netherite at a smithing table, for real materials. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSmithingTests {
    private static final Item TEMPLATE = Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE;

    /** The chestplate he wears is made better on him, its enchantment and its wear stay; one ingot and one template are spent. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void theArmorHeWearsBecomesNetherite(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(22, 1, 16), Blocks.SMITHING_TABLE);
        ItemStack plate = new ItemStack(Items.DIAMOND_CHESTPLATE);
        plate.enchant(h.getLevel().registryAccess().holderOrThrow(Enchantments.PROTECTION), 4);
        plate.setDamageValue(100);
        companion.setItemSlot(EquipmentSlot.CHEST, plate);
        companion.setItem(0, new ItemStack(Items.NETHERITE_INGOT, 2));
        companion.setItem(1, new ItemStack(TEMPLATE, 2));
        start(h, companion, "улучши броню до незерита");
        h.succeedWhen(() -> {
            done(h, companion);
            ItemStack worn = companion.getItemBySlot(EquipmentSlot.CHEST);
            h.assertTrue(companion.didLastTaskSucceed() && worn.is(Items.NETHERITE_CHESTPLATE) && worn.isEnchanted() && worn.getDamageValue() == 100,
                    worn + " | " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.NETHERITE_INGOT) == 1 && count(companion, TEMPLATE) == 1 && count(companion, Items.DIAMOND_CHESTPLATE) == 0,
                    "Materials: " + companion.getStoredItemsForAi());
        });
    }

    /** No table about: he makes one of the iron and the planks in his bag; the leggings out of the bag go on him. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void heMakesHisOwnTableAndPutsThePieceOn(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.CRAFTING_TABLE);
        put(companion, new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.NETHERITE_INGOT), new ItemStack(TEMPLATE), new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.OAK_PLANKS, 4));
        start(h, companion, "улучши поножи");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.getItemBySlot(EquipmentSlot.LEGS).is(Items.NETHERITE_LEGGINGS), companion.getItemBySlot(EquipmentSlot.LEGS) + " | " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 0 && blocks(h, Blocks.SMITHING_TABLE) == 1, "The table: " + companion.getStoredItemsForAi());
        });
    }

    /** One ingot for two pieces: the one that guards more is made, and he says what the other lacks. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void whatTheIngotsDoNotReachIsSaid(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.SMITHING_TABLE);
        companion.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        companion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        put(companion, new ItemStack(Items.NETHERITE_INGOT), new ItemStack(TEMPLATE, 2));
        start(h, companion, "сделай себе незеритовую броню");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.NETHERITE_CHESTPLATE) && companion.getItemBySlot(EquipmentSlot.FEET).is(Items.DIAMOND_BOOTS), said);
            h.assertTrue(said.contains("На остальное не хватило: незеритовый слиток.") && count(companion, TEMPLATE) == 1, said);
        });
    }

    /** Nothing is spent on a promise: all that is missing is named at once, and the thing stays as it was. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void allThatIsMissingIsNamedAtOnce(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.SMITHING_TABLE);
        CompanionActionResult bare = order(h, companion, "сделай незеритовый нагрудник");
        h.assertTrue(!bare.success() && bare.message().contains("алмазный нагрудник, незеритовый слиток, шаблон улучшения до незерита"), bare.message());
        companion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        CompanionActionResult plate = order(h, companion, "улучши броню");
        h.assertTrue(!plate.success() && plate.message().contains("не хватает: незеритовый слиток, шаблон") && companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE), plate.message());
        companion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
        CompanionActionResult already = order(h, companion, "улучши броню");
        h.assertTrue(!already.success() && already.message().contains("Уже улучшено"), already.message());
        companion.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        put(companion, new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.NETHERITE_INGOT), new ItemStack(TEMPLATE));
        h.setBlock(new BlockPos(18, 1, 16), Blocks.AIR);
        CompanionActionResult table = order(h, companion, "улучши броню");
        h.assertTrue(!table.success() && table.message().contains("кузнечного стола") && count(companion, Items.NETHERITE_INGOT) == 1, table.message());
        h.succeed();
    }

    /** «Сделай мне»: the piece the player put in his bag is made better and is theirs; the one he wears stays on him as it is. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void thePlayersPieceIsMadeForThePlayer(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.SMITHING_TABLE);
        companion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        put(companion, ItemStack.EMPTY, new ItemStack(Items.NETHERITE_INGOT, 2), new ItemStack(TEMPLATE, 2));
        var steps = CompanionLocalCommands.actions(route("улучши мой нагрудник до незерита"));
        h.assertTrue(steps.size() == 2 && steps.get(0).type().equals("craft_item") && steps.get(1).type().equals("give_items"), "Steps: " + steps);
        PlannedAction craft = steps.getFirst();
        CompanionActionResult none = CompanionEvents.executeAction(owner(h, companion), craft.type(), craft.item(), craft.count(), PlannedAction.FOR_PLAYER);
        h.assertTrue(!none.success() && none.message().contains("алмазный нагрудник"), "His own was taken: " + none.message());
        companion.setItem(0, new ItemStack(Items.DIAMOND_CHESTPLATE));
        CompanionActionResult started = CompanionEvents.executeAction(owner(h, companion), craft.type(), craft.item(), craft.count(), PlannedAction.FOR_PLAYER);
        h.assertTrue(started.success(), started.message());
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.getItem(0).is(Items.NETHERITE_CHESTPLATE) && companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE)
                    && companion.owed("minecraft:netherite_chestplate") == 1, companion.getStoredItemsForAi() + " | " + companion.getLastTaskResult());
        });
    }

    /** «Стоп» on the way to the table: nothing is spent, and the same order said again is done. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void stoppedOnTheWayNothingIsSpent(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(27, 1, 16), Blocks.SMITHING_TABLE);
        put(companion, new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.NETHERITE_INGOT), new ItemStack(TEMPLATE));
        start(h, companion, "улучши меч");
        h.runAfterDelay(10, () -> {
            companion.stopGatheringForPlayer();
            h.assertTrue(count(companion, Items.DIAMOND_SWORD) == 1 && count(companion, Items.NETHERITE_INGOT) == 1 && count(companion, TEMPLATE) == 1, "Spent: " + companion.getStoredItemsForAi());
            start(h, companion, "сделай незеритовый меч");
            h.succeedWhen(() -> {
                done(h, companion);
                h.assertTrue(count(companion, Items.NETHERITE_SWORD) == 1 && count(companion, Items.NETHERITE_INGOT) == 0, companion.getLastTaskResult());
            });
        });
    }

    /** Netherite and diamond guard alike: the tougher one stays on him however worn it is. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aFreshDiamondPieceIsNoBetterThanAWornNetheriteOne(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        ItemStack worn = new ItemStack(Items.NETHERITE_CHESTPLATE);
        worn.setDamageValue(worn.getMaxDamage() - 60);
        companion.setItemSlot(EquipmentSlot.CHEST, worn);
        companion.setItem(0, new ItemStack(Items.DIAMOND_CHESTPLATE));
        companion.equipItem("armor", "auto");
        h.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.NETHERITE_CHESTPLATE), "Worn now: " + companion.getItemBySlot(EquipmentSlot.CHEST));
        // An iron one gives way to a diamond one, as before.
        companion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        companion.equipItem("armor", "auto");
        h.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE), "Iron kept: " + companion.getItemBySlot(EquipmentSlot.CHEST));
        h.succeed();
    }

    /** Switched off, the order is refused, said in the chat or planned by the model: nothing is spent, no table is set down. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void switchedOffNothingIsUpgraded(GameTestHelper h) {
        String planned = "[{\"action\":\"upgrade_gear\",\"item\":\"all\"}]";
        refusedThenDone(h, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD, "улучши меч",
                said("улучши меч"), CompanionPlanCodec.parsePlan(JsonParser.parseString(planned)));
    }

    /** The same for a craft_item of a netherite thing: «сделай незеритовый нагрудник», and the player's own «улучши мой меч». */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void switchedOffNoNetheriteIsCrafted(GameTestHelper h) {
        refusedThenDone(h, Items.DIAMOND_CHESTPLATE, Items.NETHERITE_CHESTPLATE, "сделай незеритовый нагрудник", said("сделай незеритовый нагрудник"));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void switchedOffThePlayersSwordIsNotUpgraded(GameTestHelper h) {
        List<PlannedAction> steps = said("улучши мой меч");
        h.assertTrue(steps.getFirst().type().equals("craft_item") && steps.getLast().type().equals("give_items"), "Steps: " + steps);
        refusedThenDone(h, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD, "улучши меч", steps);
    }

    /** Switched off on his way to the bench for his own table: the work ends with the refusal, everything is still in the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void switchedOffOnTheWayNothingIsSpent(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(27, 1, 16), Blocks.CRAFTING_TABLE);
        supply(companion, Items.DIAMOND_SWORD);
        var run = CompanionPlanRunner.run(said("улучши меч"), port(h, companion));
        boolean[] off = {false};
        h.onEachTick(() -> {
            if (off[0] || !companion.isWorking()) return;
            off[0] = true;
            dev.aicompanion.entity.CompanionSmithing.setOn(companion, false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(off[0] && run.isDone(), "The order is still running");
            h.assertTrue(run.join().failed() && run.join().report().contains("выключено"), run.join().report() + " | " + companion.getLastTaskResult());
            untouched(h, companion, Items.DIAMOND_SWORD);
        });
    }

    /** «Стоп», switched off, «продолжай»: nothing is taken up again. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void stoppedAndSwitchedOffGoOnUpgradesNothing(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(27, 1, 16), Blocks.CRAFTING_TABLE);
        supply(companion, Items.DIAMOND_SWORD);
        start(h, companion, "улучши меч");
        CompanionEvents.executeAction(owner(h, companion), "stop", "", 1);
        dev.aicompanion.entity.CompanionSmithing.setOn(companion, false);
        var run = CompanionPlanRunner.run(said("продолжай"), port(h, companion));
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone(), "«Продолжай» is still running");
            h.assertTrue(run.join().failed(), run.join().report());
            untouched(h, companion, Items.DIAMOND_SWORD);
        });
    }

    /** Each plan is refused through the plan's own path with nothing touched; switched on again, the order is done. */
    @SafeVarargs
    private static void refusedThenDone(GameTestHelper h, Item diamond, Item netherite, String again, List<PlannedAction>... plans) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.CRAFTING_TABLE);
        supply(companion, diamond);
        dev.aicompanion.entity.CompanionSmithing.setOn(companion, false);
        var port = port(h, companion);
        var runs = new java.util.ArrayList<java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome>>();
        runs.add(CompanionPlanRunner.run(plans[0], port));
        boolean[] on = {false};
        h.succeedWhen(() -> {
            if (!on[0]) {
                h.assertTrue(runs.getLast().isDone(), "The order is still running");
                var outcome = runs.getLast().join();
                h.assertTrue(outcome.failed() && outcome.report().contains("выключено"), outcome.report());
                untouched(h, companion, diamond);
                if (runs.size() < plans.length) {
                    runs.add(CompanionPlanRunner.run(plans[runs.size()], port));
                    h.assertTrue(false, "The next order");
                }
                on[0] = true;
                dev.aicompanion.entity.CompanionSmithing.setOn(companion, true);
                start(h, companion, again);
            }
            done(h, companion);
            h.assertTrue(count(companion, netherite) == 1 && count(companion, Items.NETHERITE_INGOT) == 0, companion.getLastTaskResult());
        });
    }

    private static void supply(CompanionEntity companion, Item diamond) {
        put(companion, new ItemStack(diamond), new ItemStack(Items.NETHERITE_INGOT), new ItemStack(TEMPLATE), new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.OAK_PLANKS, 4));
    }

    private static void untouched(GameTestHelper h, CompanionEntity companion, Item diamond) {
        h.assertTrue(!companion.isWorking() && blocks(h, Blocks.SMITHING_TABLE) == 0 && count(companion, diamond) == 1 && count(companion, Items.NETHERITE_INGOT) == 1
                && count(companion, TEMPLATE) == 1 && count(companion, Items.IRON_INGOT) == 2 && count(companion, Items.OAK_PLANKS) == 4, "Touched: " + companion.getStoredItemsForAi());
    }

    private static List<PlannedAction> said(String words) { return CompanionLocalCommands.actions(route(words)); }

    private static CompanionServerPlanPort port(GameTestHelper h, CompanionEntity companion) {
        return new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-smith-off", () -> false);
    }

    /** The orders are read without the model, a question, a «не» and another thing are not; the model's step is checked. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void theOrdersAreReadWithoutTheModel(GameTestHelper h) {
        String[][] orders = {{"Олег, улучши броню до незерита", "companion work upgrade_gear 1 armor"}, {"улучши кирку", "companion work upgrade_gear 1 pickaxe"},
                {"улучши свою алмазную кирку на кузнечном столе", "companion work upgrade_gear 1 pickaxe"}, {"прокачай все снаряжение", "companion work upgrade_gear 1 all"},
                {"скрафти полный сет незеритовой брони", "companion work upgrade_gear 1 armor"}, {"улучши мой меч", "companion work craft_item 1 minecraft:netherite_sword give"},
                {"сделай незеритовый шлем", "companion work craft_item 1 minecraft:netherite_helmet"}};
        for (String[] order : orders) h.assertTrue(order[1].equals(route(order[0])), "«" + order[0] + "» → " + route(order[0]));
        for (String said : new String[]{"не улучшай броню", "улучши броню?", "улучши дом", "улучши мою броню", "улучши броню и дом", "улучши железный меч", "а ты улучшишь броню", "сделай мне незеритовую броню"}) {
            String routed = route(said);
            h.assertTrue(routed == null || !routed.contains("upgrade_gear") && !routed.contains("netherite"), "«" + said + "» → " + routed);
        }
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"upgrade_gear\",\"item\":\"armor\"}]"));
        h.assertTrue(steps.equals(List.of(new PlannedAction("upgrade_gear", 0, 1, "armor", "auto", "near_player"))), "Decoded: " + steps);
        for (String json : new String[]{"[{\"action\":\"upgrade_gear\",\"item\":\"броня\"}]", "[{\"action\":\"upgrade_gear\"}]"}) {
            boolean refused;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString(json)); refused = false; } catch (IllegalStateException invalid) { refused = true; }
            h.assertTrue(refused, "Decoded: " + json);
        }
        h.succeed();
    }

    /** The test server speaks English: the names the orders are read by, as the player's game shows them. */
    private static final Map<String, String> RU = Map.of("netherite_helmet", "Незеритовый шлем", "netherite_chestplate", "Незеритовый нагрудник", "netherite_sword", "Незеритовый меч");
    private static String route(String said) {
        return CompanionLocalCommands.route(said, "Олег", item -> RU.getOrDefault(BuiltInRegistries.ITEM.getKey(item).getPath(), "?"));
    }

    /** The words of the player, through the chat's own path to the step of a plan. */
    private static CompanionActionResult order(GameTestHelper h, CompanionEntity companion, String said) {
        PlannedAction step = CompanionLocalCommands.action(route(said));
        h.assertTrue(step != null, "«" + said + "» → " + route(said));
        return CompanionEvents.executeAction(owner(h, companion), step.type(), step.item(), step.count());
    }
    private static void start(GameTestHelper h, CompanionEntity companion, String said) {
        CompanionActionResult started = order(h, companion, said);
        h.assertTrue(started.success() && companion.isWorking(), "«" + said + "»: " + started.message());
    }
    private static void put(CompanionEntity companion, ItemStack... bag) { for (int i = 0; i < bag.length; i++) companion.setItem(i, bag[i]); }
    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        return companion;
    }
    private static net.minecraft.server.level.ServerPlayer owner(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }
    private static void done(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
    }
    private static int blocks(GameTestHelper h, net.minecraft.world.level.block.Block block) {
        int result = 0;
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(31, 4, 31))) if (h.getBlockState(pos).is(block)) result++;
        return result;
    }
    private static int count(CompanionEntity companion, Item item) {
        int found = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) found += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : EquipmentSlot.values()) if (slot != EquipmentSlot.BODY && companion.getItemBySlot(slot).is(item)) found += companion.getItemBySlot(slot).getCount();
        return found;
    }
}
