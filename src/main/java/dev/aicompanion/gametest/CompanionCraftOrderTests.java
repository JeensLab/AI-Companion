package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

/** «Создай ведро», «скрафти 3 факела»: a thing by its name in the game is made without the model (stream 20.12). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCraftOrderTests {
    /** The game's Russian names of what the phrases are about; the test server runs en_us. */
    private static final Map<String, String> RU = Map.ofEntries(Map.entry("bucket", "Ведро"), Map.entry("water_bucket", "Ведро воды"),
            Map.entry("furnace", "Печь"), Map.entry("torch", "Факел"), Map.entry("stick", "Палка"), Map.entry("chest", "Сундук"),
            Map.entry("crafting_table", "Верстак"), Map.entry("compass", "Компас"), Map.entry("composter", "Компостница"),
            Map.entry("stone_sword", "Каменный меч"), Map.entry("stone_pickaxe", "Каменная кирка"), Map.entry("iron_pickaxe", "Железная кирка"),
            Map.entry("oak_door", "Дубовая дверь"), Map.entry("spruce_door", "Еловая дверь"), Map.entry("oak_planks", "Дубовые доски"),
            Map.entry("glass", "Стекло"), Map.entry("saddle", "Седло"), Map.entry("brick", "Кирпич"), Map.entry("bricks", "Кирпичи"),
            Map.entry("stonecutter", "Камнерез"), Map.entry("bow", "Лук"), Map.entry("obsidian", "Обсидиан"),
            Map.entry("tripwire_hook", "Крюк"), Map.entry("bowl", "Миска"), Map.entry("anvil", "Наковальня"), Map.entry("cauldron", "Котёл"));

    private static String route(String phrase) {
        return CompanionLocalCommands.route(phrase, "Олег", item -> RU.getOrDefault(BuiltInRegistries.ITEM.getKey(item).getPath(), "?"));
    }

    @GameTest(template = "empty")
    public static void aThingByItsNameIsMadeWithoutTheModel(GameTestHelper h) {
        for (String[] said : new String[][]{
                {"создай ведро", "1 minecraft:bucket"}, {"Олег, скрафти 3 факела!", "3 minecraft:torch"}, {"сделай два ведра", "2 minecraft:bucket"},
                {"изготовь 5 вёдер", "5 minecraft:bucket"}, {"сделай 8 палок", "8 minecraft:stick"}, {"сделай печку", "1 minecraft:furnace"},
                {"создай новую печь", "1 minecraft:furnace"}, {"сделай ещё 2 печи, пожалуйста", "2 minecraft:furnace"},
                {"сделай верстак", "1 minecraft:crafting_table"}, {"сделай себе кирку каменную", "1 minecraft:stone_pickaxe"},
                {"скрафти стак факелов", "64 minecraft:torch"}, {"сделай 3 штуки стекла", "3 minecraft:glass"}, {"сделай луки", "1 minecraft:bow"},
                {"сделай 2 наковальни", "2 minecraft:anvil"}, {"сделай 3 котла", "3 minecraft:cauldron"},
                {"сделай кирпич", "1 minecraft:brick"}, {"сделай кирпичи", "1 minecraft:bricks"},
                {"сделай мне ведро", "1 minecraft:bucket give"}, {"скрафти для меня железную кирку", "1 minecraft:iron_pickaxe give"},
                {"Сделай каменный меч и дай его мне", "1 minecraft:stone_sword give"}, {"создай 2 факела, отдай мне", "2 minecraft:torch give"}}) {
            String command = route(said[0]);
            h.assertTrue(("companion work craft_item " + said[1]).equals(command), "«" + said[0] + "» became " + command);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void whatIsNoPlainOrderStaysWithTheModel(GameTestHelper h) {
        for (String phrase : List.of("сделай дверь", "сделай доски", "сделай меч", "сделай кирку", "сделай маску", "сделай полку", "сделай седло", "сделай компот", "сделай камень",
                "сделай красивый сундук", "сделай ведро воды", "сделай печь и верстак", "создай печь и приготовь в ней мясо", "сделай ведро, потом сходи за водой",
                "сделай 0 вёдер", "скрафти 100 факелов", "сделай все факелы", "сделай 2 ведра и 3 факела", "сделай ведро?", "не делай ведро",
                "сделай сундук у дома", "сделай что-нибудь", "ты сделал ведро", "сделай", "сделай мне")) {
            String command = route(phrase);
            h.assertTrue(command == null || !command.contains("craft_item"), "«" + phrase + "» became " + command);
        }
        // The grammars that read «сделай» before this one keep their phrases.
        h.assertTrue("companion work obtain_item 10 minecraft:obsidian".equals(route("сделай обсидиан")), "Obsidian: " + route("сделай обсидиан"));
        h.assertTrue("companion work obtain_item 1 minecraft:bed".equals(route("сделай кровать")), "Bed: " + route("сделай кровать"));
        h.succeed();
    }

    /** The stream's own order, from the words to the thing: the ingots of his bag become a bucket, and «мне» puts it at the player's feet. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void theBucketOfTheStreamIsMade(GameTestHelper h) { run(h, "создай ведро", 1); }

    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void theBucketForThePlayerIsHandedOver(GameTestHelper h) { run(h, "сделай мне ведро", 0); }

    private static void run(GameTestHelper h, String phrase, int kept) {
        for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        BlockPos at = new BlockPos(4, 1, 4);
        h.setBlock(new BlockPos(5, 1, 6), Blocks.CRAFTING_TABLE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(6, 1, 4));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        var future = CompanionPlanRunner.run(CompanionLocalCommands.actions(route(phrase)),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-craft-order", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(c, Items.IRON_INGOT) == 0 && count(c, Items.BUCKET) == kept, "Bag: " + c.getStoredItemsSummary() + ", " + report);
            h.assertTrue(kept == 1 || owner.getInventory().countItem(Items.BUCKET) + h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    owner.getBoundingBox().inflate(6), drop -> drop.getItem().is(Items.BUCKET)).size() == 1, "The player got no bucket: " + report);
        });
    }

    private static int count(CompanionEntity c, Item item) {
        int count = c.getMainHandItem().is(item) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
