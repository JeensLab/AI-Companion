package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * «Выкопай всю руду», «набери всю воду» (ticket 52): «всё» is no number but the end of what there is — the reachable ore of the kind in
 * honest sight while the bag has room, and every empty bucket of his. Without the word the order keeps its count.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineAllTests {
    private static final int SURFACE = 6; // feet level above the top layer of the buried arena
    private static final String NO_MORE = "Больше доступной руды «железная руда» рядом нет.";

    /** Twenty two iron ore in the face of a wall: all of them, past the sixteen of one order, and the end is a success. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void allTheOreInSightIsMinedPastSixteen(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> ores = face(h, 1, 2, 11, 21);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success() && result.message().startsWith("Добыл 22 блока ") && result.message().contains(NO_MORE),
                    "Not all of it: " + result);
            h.assertTrue(count(companion, Items.RAW_IRON) == 22, "Raw iron: " + companion.getStoredItemsSummary());
            for (BlockPos ore : ores) h.assertTrue(h.getBlockState(ore).isAir(), "Ore left at " + ore);
        });
    }

    /** The ten minutes of an order run from the last ore block mined: a time almost spent at the start still ends with all of it. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void everyOreBlockMinedRenewsTheTimeOfAnOrderForAll(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        face(h, 1, 2, 11, 21);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        deadlineIn(h, companion, 300);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.RAW_IRON) == 22,
                    count(companion, Items.RAW_IRON) + " of 22 | " + companion.getLastTaskResult());
        });
    }

    /** Nothing in sight: the honest refusal of any order, with nothing dug, and the line the player hears says he found none. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void allWithNothingInSightIsTheHonestRefusal(GameTestHelper h) {
        CompanionEntity companion = buried(h);
        BlockPos ore = new BlockPos(16, 3, 23); h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && !result.success() && result.message().startsWith("Добыл 0 блоков «железная руда»")
                    && result.message().contains("Не вижу рядом руды"), "Result: " + result);
            String said = CompanionDialogue.summarize(List.of(new PlannedAction("mine_ore", 0, PlannedAction.ALL_CARRIED, "minecraft:iron_ore")),
                    "План остановлен: " + result.message());
            h.assertTrue("Не нашёл железа поблизости.".equals(said), "Heard: " + said);
            h.assertTrue(h.getBlockState(ore).is(Blocks.IRON_ORE), "Ore taken");
            for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) for (int y = 1; y < SURFACE; y++)
                h.assertTrue(!h.getBlockState(new BlockPos(x, y, z)).isAir(), "Dug at " + x + "," + y + "," + z);
        });
    }

    /** One ore in the wall and one he sees on a pillar too high for him: the order ends, with what he got and what he could not reach. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void anOreOutOfReachStillEndsAnOrderForAll(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos near = new BlockPos(20, 2, 16), high = new BlockPos(24, 9, 16);
        h.setBlock(near, Blocks.IRON_ORE);
        for (int y = 1; y < high.getY(); y++) h.setBlock(new BlockPos(high.getX(), y, high.getZ()), Blocks.BEDROCK);
        h.setBlock(high, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && said.contains("Добыл 1 блок ") && said.contains(NO_MORE)
                    && said.contains("К 1 не нашёл безопасного хода"), "Result: " + said);
            h.assertTrue(h.getBlockState(high).is(Blocks.IRON_ORE) && h.getBlockState(near).isAir(), "Wrong ore taken");
        });
    }

    /** Room in the bag for two more raw iron: the order for all ends there, done, and says why the rest stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aFullBagEndsAnOrderForAllAsDone(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> ores = face(h, 2, 2, 13, 19);
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 62));
        for (int slot = 1; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && said.contains("Добыл 2 блока ") && said.contains("В сумке больше нет места, остальную руду оставил."),
                    "Result: " + said);
            String heard = CompanionDialogue.summarize(List.of(new PlannedAction("mine_ore", 0, PlannedAction.ALL_CARRIED, "minecraft:iron_ore")), said);
            h.assertTrue("Готово, накопал железа: 2 блока руды. Сумка забита, остальную оставил.".equals(heard), "Heard: " + heard);
            h.assertTrue(count(companion, Items.RAW_IRON) == 64 && ores.stream().filter(ore -> h.getBlockState(ore).is(Blocks.IRON_ORE)).count() == 5,
                    "Bag: " + companion.getStoredItemsSummary());
        });
    }

    /** «Ко мне» in the middle: the rest put aside is still all of it, through a save and a load too. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void anOrderForAllPutAsideResumesAsAll(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        List<BlockPos> ores = face(h, 2, 2, 11, 21);
        ores.addAll(face(h, 3, 3, 11, 21));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        CompanionEntity[] current = {companion};
        int[] stage = {0};
        h.onEachTick(() -> {
            if (stage[0] != 0 || count(companion, Items.RAW_IRON) < 2) return;
            stage[0] = 1;
            CompanionEvents.executeAction(player, "come", "", 1);
            CompoundTag data = new CompoundTag();
            companion.saveWithoutId(data);
            boolean saved = "mine_ore".equals(data.getString("ParkedAction")) && data.getInt("ParkedCount") == PlannedAction.ALL_CARRIED;
            companion.discard();
            h.runAfterDelay(1, () -> {
                CompanionEntity replacement = AICompanionMod.COMPANION.get().create(h.getLevel());
                replacement.load(data);
                h.getLevel().addFreshEntity(replacement);
                current[0] = replacement;
                stage[0] = saved ? 2 : -1;
            });
        });
        h.assertTrue(companion.startWork("mine_ore", "iron", PlannedAction.ALL_CARRIED).success(), "Order for all the ore not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(stage[0] >= 0, "The order for all was not saved as one: " + companion.getLastTaskResult());
            h.assertTrue(stage[0] == 2, "Not reloaded yet");
            done(h, current[0]);
            h.assertTrue(count(current[0], Items.RAW_IRON) == ores.size(), count(current[0], Items.RAW_IRON) + " of " + ores.size() + " | " + current[0].getLastTaskResult());
        });
    }

    /** The words: «всю», «всё» make the ore step one order for all of it, by a direct command or the model's plan; nothing else does. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void onlyTheWordAllTakesTheCountOffAnOreOrder(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        Object[][] direct = {
                {"добудь всё железо, что видишь", "mine_ore", 0}, {"Олег, выкопай весь уголь", "mine_ore", 0}, {"накопай всю медь рядом", "mine_ore", 0},
                {"добудь железо всё", "mine_ore", 0}, {"добудь все алмазы рядом", "mine_ore", 0},
                {"добудь железо", "mine_ore", 4}, {"добудь 5 железа", "mine_ore", 5}, {"добудь железо сколько сможешь", "mine_ore", 16},
                {"добудь все алмазы", "pursue_goal", 64}};
        for (Object[] phrase : direct) {
            String route = CompanionLocalCommands.route((String) phrase[0], "Олег");
            PlannedAction step = route == null ? null : CompanionLocalCommands.actions(route).getFirst();
            boolean goal = "pursue_goal".equals(phrase[1]);
            if (step == null || !step.type().equals(phrase[1]) || !goal && step.count() != (int) phrase[2]) wrong.add("«" + phrase[0] + "» -> " + route);
        }
        String iron = "{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\"}", coal = "{\"action\":\"mine_ore\",\"item\":\"minecraft:coal_ore\"}";
        for (String said : new String[]{"выкопай всю руду", "Выкопай, пожалуйста, всю руду", "добудь всё железо и уголь всё", "там руда, выкопай всё",
                "добудь всю железную руду и уголь, что видишь, весь уголь", "накопай всё, что видишь"}) {
            var steps = modelPlan(said, "[" + iron + "," + coal + "]");
            if (!steps.stream().allMatch(step -> step.count() == PlannedAction.ALL_CARRIED) || steps.size() != 2) wrong.add("«" + said + "» -> " + steps);
        }
        // A long list of one kind is one order for all of it.
        var long40 = modelPlan("добудь всё железо", "[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":40}]");
        if (long40.size() != 1 || long40.getFirst().count() != PlannedAction.ALL_CARRIED) wrong.add("one kind is not one order: " + long40);
        // Not the word «all», or not of the ore: the count stays what it was.
        for (String said : new String[]{"добудь железо", "ну всё, накопай железа", "накопай железа и всё", "накопай железа, это всё", "все равно накопай железа",
                "добудь железо, пока все спят", "добудь всё железо, 4 штуки", "не выкапывай всю руду, добудь железа"}) {
            var steps = modelPlan(said, "[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4}]");
            if (steps.stream().anyMatch(step -> step.type().equals("mine_ore") && step.count() == PlannedAction.ALL_CARRIED)) wrong.add("«" + said + "» takes all");
        }
        var smelting = modelPlan("добудь руду железа и переплавь всё железо",
                "[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":4},{\"action\":\"smelt_items\",\"item\":\"minecraft:raw_iron\"}]");
        if (smelting.getFirst().count() == PlannedAction.ALL_CARRIED) wrong.add("«всё» of the smelting took the ore: " + smelting);
        var coalOnly = modelPlan("выкопай весь уголь и железо", "[" + iron + "," + coal + "]");
        if (coalOnly.getFirst().count() == PlannedAction.ALL_CARRIED || coalOnly.getLast().count() != PlannedAction.ALL_CARRIED) wrong.add("«весь уголь»: " + coalOnly);
        // The model itself still cannot write it: its count is checked as before.
        try {
            CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":0}]"));
            wrong.add("the codec takes count 0 for ore from the model");
        } catch (IllegalStateException expected) { }
        PlannedAction all = new PlannedAction("mine_ore", 0, PlannedAction.ALL_CARRIED, "minecraft:iron_ore");
        if (CompanionServerPlanPort.limitSeconds(all) != 0) wrong.add("the plan cuts an order for all after " + CompanionServerPlanPort.limitSeconds(all) + " s");
        String told = CompanionDialogue.describeAll(List.of(all));
        if (told.contains("0") || !told.contains("всё")) wrong.add("described as «" + told + "»");
        h.assertTrue(wrong.isEmpty(), "Wrong: " + wrong);
        h.succeed();
    }

    /** «Набери всю воду»: every empty bucket of his filled, however many; the full one stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void allTheWaterIsAsManyBucketsAsAreEmpty(GameTestHelper h) {
        CompanionEntity companion = shore(h);
        companion.setItem(0, new ItemStack(Items.BUCKET, 3));
        companion.setItem(1, new ItemStack(Items.WATER_BUCKET));
        companion.setItem(2, new ItemStack(Items.BUCKET));
        String route = CompanionLocalCommands.route("Олег, набери всю воду", "Олег");
        h.assertTrue("companion work fill_bucket 0 minecraft:water_bucket".equals(route), "Not a direct order: " + route);
        var plan = CompanionPlanRunner.run(CompanionLocalCommands.actions(route),
                new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-water-all", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.WATER_BUCKET) == 5 && count(companion, Items.BUCKET) == 0,
                    "Buckets: " + companion.getStoredItemsSummary() + " · " + plan.join().report());
            h.assertTrue(plan.join().report().contains("Набрал воды в вёдра: 4 шт."), plan.join().report());
        });
    }

    /** No empty bucket: the refusal of today, by the direct order and by the model's plan alike; nothing is made for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void allTheWaterWithNoEmptyBucketIsRefused(GameTestHelper h) {
        CompanionEntity companion = shore(h);
        companion.setItem(0, new ItemStack(Items.WATER_BUCKET));
        companion.setItem(1, new ItemStack(Items.IRON_INGOT, 3));
        var steps = modelPlan("набери всю воду", "[{\"action\":\"obtain_item\",\"item\":\"minecraft:water_bucket\",\"count\":1}]");
        h.assertTrue(steps.equals(List.of(new PlannedAction("fill_bucket", 0, PlannedAction.ALL_CARRIED, "minecraft:water_bucket"))), "Plan: " + steps);
        h.assertTrue(!CompanionDialogue.describeAll(steps).contains("0"), "Described as «" + CompanionDialogue.describeAll(steps) + "»");
        // Without the word the model's plan is left alone.
        h.assertTrue(modelPlan("набери воды", "[{\"action\":\"obtain_item\",\"item\":\"minecraft:water_bucket\",\"count\":1}]").getFirst().type().equals("obtain_item"),
                "A plain order for water changed");
        var plan = CompanionPlanRunner.run(steps, new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-water-none", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(plan.join().report().contains("Нет пустого ведра."), plan.join().report());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 3 && count(companion, Items.WATER_BUCKET) == 1, "Bag: " + companion.getStoredItemsSummary());
        });
    }

    private static List<PlannedAction> modelPlan(String said, String json) {
        return CompanionPlanRequirements.apply(said, new CompanionReply("ок", CompanionPlanCodec.parsePlan(JsonParser.parseString(json)))).actions();
    }

    private static CompanionEntity flat(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        bind(h, companion);
        return companion;
    }

    /** A stone wall three high across the arena at x=20..23, facing Oleg. */
    private static void wall(GameTestHelper h) {
        for (int x = 20; x <= 23; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
    }

    /** Iron ore in the face of the wall turned to him. */
    private static List<BlockPos> face(GameTestHelper h, int fromY, int toY, int fromZ, int toZ) {
        List<BlockPos> ores = new ArrayList<>();
        for (int y = fromY; y <= toY; y++) for (int z = fromZ; z <= toZ; z++) {
            BlockPos ore = new BlockPos(20, y, z);
            h.setBlock(ore, Blocks.IRON_ORE);
            ores.add(ore);
        }
        return ores;
    }

    private static CompanionEntity buried(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < SURFACE; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 || x == 0 || x == 31 || z == 0 || z == 31 ? Blocks.BEDROCK
                    : y <= 3 ? Blocks.STONE : y == SURFACE - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, SURFACE, 16);
        bind(h, companion);
        return companion;
    }

    /** A lake of living water let into flat ground, and Oleg beside it. */
    private static CompanionEntity shore(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int x = 19; x <= 23; x++) for (int z = 14; z <= 18; z++) {
            h.setBlock(new BlockPos(x, 2, z), Blocks.WATER);
            h.assertTrue(h.getLevel().getFluidState(h.absolutePos(new BlockPos(x, 2, z))).isSourceOfType(Fluids.WATER), "No water");
        }
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 3, 16);
        bind(h, companion);
        companion.setFollowing(false);
        return companion;
    }

    private static void bind(GameTestHelper h, CompanionEntity companion) {
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
    }

    private static void deadlineIn(GameTestHelper h, CompanionEntity companion, int ticks) {
        try {
            var work = CompanionEntity.class.getDeclaredField("work"); work.setAccessible(true);
            var deadline = work.get(companion).getClass().getDeclaredField("deadline"); deadline.setAccessible(true);
            deadline.setLong(work.get(companion), h.getLevel().getGameTime() + ticks);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static void done(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
    }

    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
