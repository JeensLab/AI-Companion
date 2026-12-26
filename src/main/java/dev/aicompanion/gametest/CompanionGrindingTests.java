package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionGrinding;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** «Почини кирку» folds two alike as the crafting grid does; «сними чары» at a grindstone, the experience left at the stone. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGrindingTests {
    /**
     * Two worn iron pickaxes become one: 50 + 100 left and the game's 5% of 250 on top. The more worn one was in the second hand:
     * the folded one stays in the main hand, the second hand is emptied.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void twoWornPickaxesAreFoldedIntoOne(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, worn(Items.IRON_PICKAXE, 100)); companion.setItemSlot(EquipmentSlot.OFFHAND, worn(Items.IRON_PICKAXE, 50));
        CompanionActionResult result = CompanionEvents.executeAction(owner(h, companion), "repair_item", "pickaxe", 1);
        h.assertTrue(result.success() && result.message().contains("162 из 250"), "Repair: " + result.message());
        h.assertTrue(count(companion, Items.IRON_PICKAXE) == 1 && left(companion, Items.IRON_PICKAXE) == 162, "Pickaxes after: " + companion.getStoredItemsSummary());
        h.assertTrue(companion.getMainHandItem().is(Items.IRON_PICKAXE) && companion.getOffhandItem().isEmpty(), "Hands: " + companion.getMainHandItem() + ", " + companion.getOffhandItem());
        h.succeed();
    }

    /** A whole one folded with a worn one is only the whole one again, and a named one would lose its name: neither is folded. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aWholeOrANamedOneIsNotFolded(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, worn(Items.IRON_PICKAXE, 249)); companion.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        CompanionActionResult whole = CompanionEvents.executeAction(owner(h, companion), "repair_item", "pickaxe", 1);
        h.assertTrue(!whole.success() && count(companion, Items.IRON_PICKAXE) == 2, "A whole one was folded: " + whole.message());
        ItemStack named = worn(Items.IRON_PICKAXE, 50);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Любимая"));
        companion.setItem(1, named);
        CompanionActionResult name = CompanionEvents.executeAction(owner(h, companion), "repair_item", "pickaxe", 1);
        h.assertTrue(!name.success() && name.message().contains("особенная") && count(companion, Items.IRON_PICKAXE) == 2, "A named one was folded: " + name.message());
        h.succeed();
    }

    /** A curse is kept by the grid's repair, so two cursed worn pickaxes are folded, the curse still on. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aCursedPairIsFolded(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, enchanted(h, worn(Items.STONE_PICKAXE, 10), Enchantments.VANISHING_CURSE, 1));
        companion.setItem(1, enchanted(h, worn(Items.STONE_PICKAXE, 20), Enchantments.VANISHING_CURSE, 1));
        CompanionActionResult result = CompanionEvents.executeAction(owner(h, companion), "repair_item", "pickaxe", 1);
        h.assertTrue(result.success() && count(companion, Items.STONE_PICKAXE) == 1 && all(companion, Items.STONE_PICKAXE).getFirst().isEnchanted(), "Repair: " + result.message());
        h.succeed();
    }

    /** Elytra sit in the chest slot too: «сними чары с нагрудника» grinds the chestplate, though the elytra's enchantments are cheaper. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void elytraAreNoChestplate(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.GRINDSTONE);
        companion.setItem(0, enchanted(h, new ItemStack(Items.ELYTRA), Enchantments.UNBREAKING, 1));
        companion.setItem(1, enchanted(h, new ItemStack(Items.IRON_CHESTPLATE), Enchantments.PROTECTION, 4));
        // The model sees which of his things are enchanted: it is what «сними чары» is about.
        h.assertTrue(companion.getStoredItemsForAi().contains("minecraft:iron_chestplate (с чарами)"), "For the model: " + companion.getStoredItemsForAi());
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "disenchant_item", "chestplate", 1).success(), "Order refused");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && companion.getItem(0).isEnchanted() && !companion.getItem(1).isEnchanted(),
                    companion.getLastTaskResult() + " | " + companion.getItem(0) + ", " + companion.getItem(1));
        });
    }

    /** Four worn stone pickaxes: the two most worn are folded; the next pair would lose durability, so it is left. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void pairsAreFoldedOnlyWhileNothingIsLost(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, worn(Items.STONE_PICKAXE, 120)); companion.setItem(1, worn(Items.STONE_PICKAXE, 10));
        companion.setItem(2, worn(Items.STONE_PICKAXE, 100)); companion.setItem(3, worn(Items.STONE_PICKAXE, 20));
        CompanionActionResult result = CompanionEvents.executeAction(owner(h, companion), "repair_item", "minecraft:stone_pickaxe", 1);
        h.assertTrue(result.success() && count(companion, Items.STONE_PICKAXE) == 3, "Repair: " + result.message() + " | " + companion.getStoredItemsSummary());
        // 10 + 20 + 131 * 5 / 100 = 36; 36 + 100 + 6 would be more than 131.
        h.assertTrue(lefts(companion, Items.STONE_PICKAXE).equals(List.of(36, 100, 120)), "Left: " + lefts(companion, Items.STONE_PICKAXE));
        h.succeed();
    }

    /** The player asked: the first pair is folded even when some of it is lost, and the loss is said. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void theFirstPairIsFoldedWithTheLossSaid(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, worn(Items.STONE_PICKAXE, 100)); companion.setItem(1, worn(Items.STONE_PICKAXE, 120));
        CompanionActionResult result = CompanionEvents.executeAction(owner(h, companion), "repair_item", "pickaxe", 1);
        // 100 + 120 + 6 - 131 = 95 lost.
        h.assertTrue(result.success() && result.message().contains("95 прочности пропало") && lefts(companion, Items.STONE_PICKAXE).equals(List.of(131)),
                "Repair: " + result.message() + " | " + lefts(companion, Items.STONE_PICKAXE));
        h.succeed();
    }

    /** An enchanted one is never folded: its enchantments would be lost. Nothing changes and he says why. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void anEnchantedOneIsNotFolded(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, worn(Items.IRON_PICKAXE, 50));
        ItemStack fortune = enchanted(h, worn(Items.IRON_PICKAXE, 60), Enchantments.FORTUNE, 3);
        companion.setItemSlot(EquipmentSlot.MAINHAND, fortune);
        CompanionActionResult result = CompanionEvents.executeAction(owner(h, companion), "repair_item", "pickaxe", 1);
        h.assertTrue(!result.success() && result.message().contains("с чарами"), "Repair: " + result.message());
        h.assertTrue(count(companion, Items.IRON_PICKAXE) == 2 && companion.getMainHandItem().isEnchanted(), "Pickaxes changed: " + companion.getStoredItemsSummary());
        h.succeed();
    }

    /** A grindstone eight blocks away: he walks there, the sword loses its enchantment, the experience lies at the stone. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void enchantmentsAreGroundOffAtTheGrindstone(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        BlockPos stone = new BlockPos(24, 1, 16);
        h.setBlock(stone, Blocks.GRINDSTONE);
        companion.setItem(0, enchanted(h, new ItemStack(Items.IRON_SWORD), Enchantments.SHARPNESS, 3));
        CompanionActionResult started = CompanionEvents.executeAction(owner(h, companion), "disenchant_item", "sword", 1);
        h.assertTrue(started.success(), "Order refused: " + started.message());
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Опыт лежит у точила"), companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_SWORD) == 1 && !companion.getItem(0).isEnchanted(), "The sword: " + companion.getItem(0));
            h.assertTrue(!h.getLevel().getEntitiesOfClass(ExperienceOrb.class, new AABB(h.absolutePos(stone)).inflate(2)).isEmpty(), "No experience at the grindstone");
        });
    }

    /** Every thing the grindstone takes, by the words he would use for it, is read back as that very thing. */
    @GameTest(template = "empty")
    public static void everyGrindableThingCanBeNamed(GameTestHelper h) {
        List<String> wrong = new java.util.ArrayList<>();
        int named = 0;
        for (Item item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
            if (!id.getNamespace().equals("minecraft") || !new ItemStack(item).isDamageableItem() && item != Items.ENCHANTED_BOOK) continue;
            String said = CompanionGrinding.phrase(item), routed = CompanionLocalCommands.route(said, "Олег");
            if (!("companion work disenchant_item 1 " + id).equals(routed)) wrong.add(id.getPath() + ": «" + said + "» → " + routed);
            named++;
        }
        h.assertTrue(named > 60 && wrong.isEmpty(), named + " things, not read back: " + wrong);
        h.succeed();
    }

    /** The hint of a repair names the thing that stands in the way, and saying it grinds that one: the iron one keeps its enchantment. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void theRepairHintLeadsToThatThing(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.GRINDSTONE);
        companion.setItem(0, enchanted(h, new ItemStack(Items.IRON_PICKAXE), Enchantments.EFFICIENCY, 1));
        companion.setItem(1, enchanted(h, worn(Items.WOODEN_PICKAXE, 20), Enchantments.FORTUNE, 3));
        companion.setItem(2, worn(Items.WOODEN_PICKAXE, 30));
        CompanionActionResult repair = CompanionEvents.executeAction(owner(h, companion), "repair_item", "pickaxe", 1);
        String said = "сними чары с деревянной кирки";
        h.assertTrue(!repair.success() && repair.message().contains("«" + said + "»"), "Hint: " + repair.message());
        // Heard whole: «деревянной» is not taken for a felling that found no tree.
        String heard = CompanionDialogue.summarize(List.of(new PlannedAction("repair_item", 0, 1, "pickaxe", "auto", "near_player")), "План остановлен: " + repair.message());
        h.assertTrue(heard.contains("«" + said + "»"), "Heard: " + heard);
        var step = CompanionLocalCommands.actions(CompanionLocalCommands.route(said, "Олег")).getFirst();
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), step.type(), step.item(), step.count()).success(), "Order refused");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && companion.getItem(0).isEnchanted() && !companion.getItem(1).isEnchanted(), companion.getLastTaskResult());
        });
    }

    /** Two whole ones would not be folded with the enchantments off either: no word of the grindstone. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void noHintWhereNothingWouldBeFolded(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, enchanted(h, new ItemStack(Items.IRON_PICKAXE), Enchantments.EFFICIENCY, 1));
        companion.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        CompanionActionResult whole = CompanionEvents.executeAction(owner(h, companion), "repair_item", "pickaxe", 1);
        h.assertTrue(!whole.success() && !whole.message().contains("сними чары"), "Whole: " + whole.message());
        companion.setItem(1, worn(Items.IRON_PICKAXE, 50));
        CompanionActionResult one = CompanionEvents.executeAction(owner(h, companion), "repair_item", "pickaxe", 1);
        h.assertTrue(!one.success() && !one.message().contains("сними чары"), "One worn: " + one.message());
        h.succeed();
    }

    /** «С кирки», and two different ones are enchanted: he asks which, naming both, and touches nothing. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void whichOneIsAsked(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.GRINDSTONE);
        companion.setItem(0, enchanted(h, new ItemStack(Items.WOODEN_PICKAXE), Enchantments.EFFICIENCY, 1));
        companion.setItem(1, enchanted(h, new ItemStack(Items.DIAMOND_PICKAXE), Enchantments.FORTUNE, 3));
        CompanionActionResult asked = CompanionEvents.executeAction(owner(h, companion), "disenchant_item", "pickaxe", 1);
        h.assertTrue(!asked.success() && asked.message().contains("с деревянной кирки или с алмазной кирки?") && asked.message().contains("«сними чары с "), "Asked: " + asked.message());
        h.assertTrue(!companion.isWorking() && companion.getItem(0).isEnchanted() && companion.getItem(1).isEnchanted(), "Touched");
        String heard = CompanionDialogue.summarize(List.of(new PlannedAction("disenchant_item", 0, 1, "pickaxe", "auto", "near_player")), "План остановлен: " + asked.message());
        h.assertTrue(heard.contains("с алмазной кирки?"), "Heard: " + heard);
        // The question is heard when the order was one step of several, too.
        String among = CompanionDialogue.summarize(List.of(new PlannedAction("disenchant_item", 0, 1, "pickaxe", "auto", "near_player"),
                new PlannedAction("come", 0, 1, "", "auto", "near_player")), "План остановлен: " + asked.message());
        h.assertTrue(among.contains("с алмазной кирки?"), "Heard among steps: " + among);
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "disenchant_item", "minecraft:wooden_pickaxe", 1).success(), "Named one refused");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && !companion.getItem(0).isEnchanted() && companion.getItem(1).isEnchanted(), companion.getLastTaskResult());
        });
    }

    /** «All of them» is the words' to say; the model's thing stays as it is. */
    @GameTest(template = "empty")
    public static void theModelDoesNotChooseForThePlayer(GameTestHelper h) {
        var chosen = new CompanionReply("Снимаю.", List.of(new PlannedAction("disenchant_item", 0, 64, "minecraft:iron_pickaxe", "auto", "near_player")));
        for (String[] said : new String[][] {{"сними чары с кирки, пожалуйста", "1 minecraft:iron_pickaxe"}, {"убери все чары с моей кирки", "1 minecraft:iron_pickaxe"},
                {"сними чары со всех кирок, пожалуйста", "64 minecraft:iron_pickaxe"}, {"сними чары с обеих железных кирок", "64 minecraft:iron_pickaxe"},
                {"добудь 10 угля и сними чары с кирки", "1 minecraft:iron_pickaxe"}, {"сними чары со всех кирок, кроме алмазной", "1 minecraft:iron_pickaxe"}}) {
            PlannedAction step = CompanionPlanRequirements.apply(said[0], chosen).actions().getFirst();
            h.assertTrue((step.count() + " " + step.item()).equals(said[1]), "«" + said[0] + "» → " + step);
        }
        h.succeed();
    }

    /**
     * The model's thing is never widened to its kind: an enchantment comes off nothing he did not name or asked to keep, however
     * he worded that. Each case is a bag of enchanted things, the model's step and the words; a refused order touches nothing.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void theModelsThingIsNotWidened(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.GRINDSTONE);
        Item iron = Items.IRON_PICKAXE, diamond = Items.DIAMOND_PICKAXE, netherite = Items.NETHERITE_PICKAXE, sword = Items.IRON_SWORD;
        List<String> wrong = new java.util.ArrayList<>();
        ordered(h, companion, wrong, false, "сними чары со всех кирок, кроме алмазной", "minecraft:iron_pickaxe", 64, iron, diamond);
        ordered(h, companion, wrong, false, "сними чары с кирки, только не с алмазной", "minecraft:iron_pickaxe", 1, diamond);
        ordered(h, companion, wrong, false, "сними чары с кирки, только не с алмазной", "minecraft:diamond_pickaxe", 1, diamond);
        ordered(h, companion, wrong, false, "сними чары с обеих кирок, алмазную не трогай", "minecraft:netherite_pickaxe", 2, netherite, diamond);
        ordered(h, companion, wrong, false, "сними чары со всех кирок, кроме той с удачей", "pickaxe", 64, iron, diamond);
        ordered(h, companion, wrong, false, "ну сними чары", "minecraft:iron_sword", 1, sword, diamond);
        ordered(h, companion, wrong, false, "сними чары со шлема", "minecraft:turtle_helmet", 1, Items.TURTLE_HELMET, Items.DIAMOND_HELMET);
        ordered(h, companion, wrong, true, "сними чары с незерской кирки", "minecraft:netherite_pickaxe", 1, netherite, diamond);
        ordered(h, companion, wrong, true, "добудь железа и сними чары с кирки", "minecraft:iron_pickaxe", 1, iron);
        ordered(h, companion, wrong, true, "сними, пожалуйста, чары с железной кирки", "minecraft:iron_pickaxe", 1, iron, diamond);
        ordered(h, companion, wrong, true, "сними чары с меча", "minecraft:iron_sword", 1, sword, diamond);
        h.assertTrue(wrong.isEmpty(), wrong.toString());
        h.succeed();
    }

    private static void ordered(GameTestHelper h, CompanionEntity companion, List<String> wrong, boolean taken, String said, String item, int count, Item... bag) {
        for (int slot = 0; slot < companion.getContainerSize(); slot++) companion.setItem(slot, ItemStack.EMPTY);
        for (int i = 0; i < bag.length; i++) companion.setItem(i, enchanted(h, new ItemStack(bag[i]), Enchantments.UNBREAKING, 1));
        var model = new CompanionReply("Снимаю.", List.of(new PlannedAction("disenchant_item", 0, count, item, "auto", "near_player")));
        PlannedAction step = CompanionPlanRequirements.apply(said, model).actions().getFirst();
        CompanionActionResult result = CompanionEvents.executeAction(owner(h, companion), step.type(), step.item(), step.count(), step.slot());
        if (result.success() != taken || !taken && !result.message().contains("чар")) wrong.add("«" + said + "» " + item + " → " + step + " → " + result.message());
        companion.stopGatheringForPlayer();
    }

    /** «Со всех»: what came into the bag after the order was never ordered. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void onlyWhatWasCarriedAtTheOrderIsGround(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.GRINDSTONE);
        companion.setItem(0, enchanted(h, new ItemStack(Items.WOODEN_PICKAXE), Enchantments.EFFICIENCY, 1));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "disenchant_item", "pickaxe", 64).success(), "Order refused");
        companion.setItem(1, enchanted(h, new ItemStack(Items.DIAMOND_PICKAXE), Enchantments.FORTUNE, 3));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(!companion.getItem(0).isEnchanted() && companion.getItem(1).isEnchanted(), companion.getLastTaskResult());
        });
    }

    /** Of two bows with different enchantments none is picked for the player; alike ones are no choice. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void twoDifferentBowsAreNotGuessed(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        h.setBlock(new BlockPos(18, 1, 16), Blocks.GRINDSTONE);
        companion.setItem(0, enchanted(h, new ItemStack(Items.BOW), Enchantments.INFINITY, 1));
        companion.setItem(1, enchanted(h, new ItemStack(Items.BOW), Enchantments.POWER, 1));
        CompanionActionResult asked = CompanionEvents.executeAction(owner(h, companion), "disenchant_item", "minecraft:bow", 1);
        h.assertTrue(!asked.success() && asked.message().contains("они разные") && companion.getItem(1).isEnchanted(), "Asked: " + asked.message());
        // Alike ones: the more worn one is ground, the whole one keeps its enchantment.
        companion.setItem(0, enchanted(h, new ItemStack(Items.BOW), Enchantments.POWER, 1));
        companion.setItem(1, enchanted(h, worn(Items.BOW, 100), Enchantments.POWER, 1));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "disenchant_item", "minecraft:bow", 1).success(), "Alike ones refused");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && companion.getItem(0).isEnchanted() && !companion.getItem(1).isEnchanted(), companion.getLastTaskResult());
        });
    }

    /** No grindstone near, one in his bag: he sets it down beside him and grinds there. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void hisOwnGrindstoneIsSetDown(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, enchanted(h, new ItemStack(Items.IRON_SWORD), Enchantments.SHARPNESS, 1));
        companion.setItem(1, new ItemStack(Items.GRINDSTONE));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "disenchant_item", "sword", 1).success(), "Order refused");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && !companion.getItem(0).isEnchanted(), companion.getLastTaskResult());
            h.assertTrue(blocks(h, Blocks.GRINDSTONE) == 1 && count(companion, Items.GRINDSTONE) == 0, "The grindstone was not set down");
        });
    }

    /** No grindstone near and nothing to make one of: refused at once, the sword keeps its enchantment. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void noGrindstoneAndNothingToMakeOne(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItem(0, enchanted(h, new ItemStack(Items.IRON_SWORD), Enchantments.SHARPNESS, 1));
        CompanionActionResult result = CompanionEvents.executeAction(owner(h, companion), "disenchant_item", "sword", 1);
        h.assertTrue(!result.success() && result.message().contains("нет точила") && companion.getItem(0).isEnchanted(), "Order: " + result.message());
        h.succeed();
    }

    /** «Сними чары с меча» is the grindstone, not «сними меч»; «почини кирку» folds; the model's steps are checked the same way. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void ordersAreReadWithoutTheModel(GameTestHelper h) {
        h.assertTrue("companion work disenchant_item 1 sword".equals(CompanionLocalCommands.route("Олег, сними чары с меча", "Олег")), CompanionLocalCommands.route("Олег, сними чары с меча", "Олег"));
        h.assertTrue("companion work disenchant_item 64 minecraft:bow".equals(CompanionLocalCommands.route("сними чары со всех луков", "Олег")), CompanionLocalCommands.route("сними чары со всех луков", "Олег"));
        h.assertTrue("companion work repair_item 1 pickaxe".equals(CompanionLocalCommands.route("почини кирку", "Олег")), CompanionLocalCommands.route("почини кирку", "Олег"));
        h.assertTrue("companion work repair_item 1 minecraft:iron_pickaxe".equals(CompanionLocalCommands.route("Почини железные кирки", "Олег")), CompanionLocalCommands.route("Почини железные кирки", "Олег"));
        h.assertTrue("companion unequip mainhand".equals(CompanionLocalCommands.route("сними меч", "Олег")), "«сними меч» is still the hand");
        // Review 10.11, round 2: «чар» in his name or in «зачарованный» is no grindstone.
        h.assertTrue("companion unequip head".equals(CompanionLocalCommands.route("Ричард, сними шлем", "Ричард")), CompanionLocalCommands.route("Ричард, сними шлем", "Ричард"));
        h.assertTrue(String.valueOf(CompanionLocalCommands.route("возьми зачарованный меч", "Олег")).startsWith("companion equip"), CompanionLocalCommands.route("возьми зачарованный меч", "Олег"));
        // Review 10.11: anything past a thing's name is the model's to read, a wrong local guess grinds off what was to be kept.
        for (String said : new String[]{"почини кирку, потом наруби дров", "сними чары с меча, а кирку не трогай", "почини железную кирку, а не алмазную",
                "сними чары с моего меча", "почини мне кирку", "сними чары с двух мечей", "сними, пожалуйста, чары с меча", "почини деревянный шлем"}) {
            String routed = CompanionLocalCommands.route(said, "Олег");
            h.assertTrue(routed == null || !routed.contains("repair_item") && !routed.contains("disenchant_item") && !routed.contains("unequip"), "«" + said + "» → " + routed);
        }
        var steps = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"repair_item\",\"item\":\"pickaxe\"},{\"action\":\"disenchant_item\",\"item\":\"minecraft:bow\"}]"));
        h.assertTrue(steps.equals(List.of(new PlannedAction("repair_item", 0, 1, "pickaxe", "auto", "near_player"), new PlannedAction("disenchant_item", 0, 1, "minecraft:bow", "auto", "near_player"))), "Decoded: " + steps);
        for (String json : new String[]{"[{\"action\":\"repair_item\",\"item\":\"кирка\"}]", "[{\"action\":\"disenchant_item\"}]"}) {
            boolean refused;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString(json)); refused = false; } catch (IllegalStateException invalid) { refused = true; }
            h.assertTrue(refused, "Decoded: " + json);
        }
        h.succeed();
    }

    private static ItemStack worn(Item item, int left) {
        ItemStack stack = new ItemStack(item);
        stack.setDamageValue(stack.getMaxDamage() - left);
        return stack;
    }
    private static ItemStack enchanted(GameTestHelper h, ItemStack stack, ResourceKey<Enchantment> enchantment, int level) {
        stack.enchant(h.getLevel().registryAccess().holderOrThrow(enchantment), level);
        return stack;
    }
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
    private static List<ItemStack> all(CompanionEntity companion, Item item) {
        List<ItemStack> found = new java.util.ArrayList<>();
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) found.add(companion.getItem(slot));
        for (EquipmentSlot slot : EquipmentSlot.values()) if (slot != EquipmentSlot.BODY && companion.getItemBySlot(slot).is(item)) found.add(companion.getItemBySlot(slot));
        return found;
    }
    private static int count(CompanionEntity companion, Item item) { return all(companion, item).stream().mapToInt(ItemStack::getCount).sum(); }
    private static List<Integer> lefts(CompanionEntity companion, Item item) {
        return all(companion, item).stream().map(stack -> stack.getMaxDamage() - stack.getDamageValue()).sorted().toList();
    }
    private static int left(CompanionEntity companion, Item item) { return lefts(companion, item).getFirst(); }
}
