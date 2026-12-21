package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionFarmTests.blocks;
import static dev.aicompanion.gametest.CompanionFarmTests.count;
import static dev.aicompanion.gametest.CompanionFarmTests.give;
import static dev.aicompanion.gametest.CompanionFarmTests.ground;
import static dev.aicompanion.gametest.CompanionFarmTests.order;
import static dev.aicompanion.gametest.CompanionFarmTests.pond;
import static dev.aicompanion.gametest.CompanionFarmTests.result;
import static dev.aicompanion.gametest.CompanionFarmTests.spawn;

/**
 * «Посади всю пшеницу», «посади все семена», «посади всё»: every seed of the bag, as far as the ground by the water goes; several
 * kinds one after another. A named number stays that number.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSowAllTests {
    private static final int GROUND = 5;

    /**
     * Thirty two seeds: «посади 5» sows five, then «посади всю пшеницу» as a plan sows the other twenty seven, past the sixteen of a
     * numbered order. The order's time is cut to five seconds in the middle of the field: only the planted tiles may renew it.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "farm")
    public static void aNumberStaysAndAllTheWheatTakesTheRest(GameTestHelper h) {
        ground(h); pond(h, 16, 16);
        CompanionEntity companion = spawn(h, 12, 12, 10, 10, 16);
        give(companion, new ItemStack(Items.IRON_HOE), new ItemStack(Items.WHEAT_SEEDS, 32));
        long five = order(h, companion, "farm_crops", "minecraft:wheat_seeds", 5);
        var plan = new java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome>();
        boolean[] asked = {false}, cut = {false};
        h.onEachTick(() -> {
            if (asked[0] && !cut[0] && blocks(h, GROUND + 1, Blocks.WHEAT).size() >= 6) {
                shortDeadline(h, companion, 100);
                cut[0] = true;
            }
        });
        h.succeedWhen(() -> {
            if (!asked[0]) {
                CompanionActionResult first = result(h, companion, five);
                h.assertTrue(first.success() && blocks(h, GROUND + 1, Blocks.WHEAT).size() == 5 && count(companion, Items.WHEAT_SEEDS) == 27,
                        "A named number: " + blocks(h, GROUND + 1, Blocks.WHEAT).size() + " sown: " + first.message());
                String command = CompanionLocalCommands.route("Олег, посади, пожалуйста, всю пшеницу", "Олег");
                h.assertTrue("companion work farm_crops 0 minecraft:wheat_seeds".equals(command), "Phrase: " + command);
                CompanionPlanRunner.run(CompanionLocalCommands.actions(command),
                                new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-sow-all", () -> false))
                        .whenComplete((outcome, error) -> plan.complete(outcome));
                asked[0] = true;
            }
            h.assertTrue(plan.isDone(), "The plan is still running: " + companion.getLastTaskResult());
            String report = plan.join().report();
            h.assertTrue(plan.join().skipped().isEmpty() && report.contains("Готово: посадил пшеницу на 27 грядках"), "Report: " + report);
            h.assertTrue(cut[0] && blocks(h, GROUND + 1, Blocks.WHEAT).size() == 32 && count(companion, Items.WHEAT_SEEDS) == 0,
                    "Wheat " + blocks(h, GROUND + 1, Blocks.WHEAT).size() + ", seeds left " + count(companion, Items.WHEAT_SEEDS));
        });
    }

    /** «Посади всё»: each kind the bag holds, as many tiles as it has of it; the pumpkin in the bag is not cut into more seeds. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "farm")
    public static void everythingInTheBagIsSownKindAfterKind(GameTestHelper h) {
        ground(h); pond(h, 16, 16);
        CompanionEntity companion = spawn(h, 12, 12, 10, 10, 16);
        give(companion, new ItemStack(Items.IRON_HOE), new ItemStack(Items.WHEAT_SEEDS, 3), new ItemStack(Items.CARROT, 2), new ItemStack(Items.POTATO, 1),
                new ItemStack(Items.BEETROOT_SEEDS, 2), new ItemStack(Items.PUMPKIN_SEEDS, 2), new ItemStack(Items.PUMPKIN, 1));
        PlannedAction step = CompanionLocalCommands.action(CompanionLocalCommands.route("посади всё", "Олег"));
        long id = order(h, companion, step.type(), step.item(), step.count());
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success(), result.message());
            h.assertTrue(blocks(h, GROUND + 1, Blocks.WHEAT).size() == 3 && blocks(h, GROUND + 1, Blocks.CARROTS).size() == 2
                    && blocks(h, GROUND + 1, Blocks.POTATOES).size() == 1 && blocks(h, GROUND + 1, Blocks.BEETROOTS).size() == 2
                    && blocks(h, GROUND + 1, Blocks.PUMPKIN_STEM).size() == 2 && blocks(h, GROUND, Blocks.FARMLAND).size() == 10, "Field: " + result.message());
            h.assertTrue(count(companion, Items.PUMPKIN) == 1 && count(companion, Items.PUMPKIN_SEEDS) == 0 && count(companion, Items.CARROT) == 0, "Bag: " + companion.getStoredItemsSummary());
            h.assertTrue(result.message().contains("пшеницу на 3 грядках, морковь на 2 грядках, картофель на 1 грядке, свёклу на 2 грядках, тыкву на 2 грядках"), "Report: " + result.message());
            h.assertTrue(result.evidence() != null && result.evidence().workId() == id && result.evidence().count() == 10, "Evidence: " + result.evidence());
        });
    }

    /**
     * «Посади все семена» leaves the carrots alone, and the ground is the other limit: four tiles of soil, five wheat seeds and two of
     * beetroot. The four are wheat; the beetroot finds no soil, and that ends the order with its report, not with a refusal.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "farm")
    public static void allTheSeedsStopWhereTheGroundEnds(GameTestHelper h) {
        ground(h); pond(h, 16, 16);
        List<BlockPos> soil = List.of(new BlockPos(12, GROUND, 16), new BlockPos(13, GROUND, 16), new BlockPos(14, GROUND, 16), new BlockPos(14, GROUND, 15));
        for (BlockPos pos : blocks(h, GROUND, Blocks.GRASS_BLOCK)) if (!soil.contains(pos)) h.setBlock(pos, Blocks.STONE);
        CompanionEntity companion = spawn(h, 12, 12, 10, 10, 16);
        give(companion, new ItemStack(Items.IRON_HOE), new ItemStack(Items.WHEAT_SEEDS, 5), new ItemStack(Items.BEETROOT_SEEDS, 2), new ItemStack(Items.CARROT, 3));
        long id = order(h, companion, "farm_crops", "seeds", 0);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success(), result.message());
            h.assertTrue(blocks(h, GROUND + 1, Blocks.WHEAT).size() == 4 && blocks(h, GROUND + 1, Blocks.CARROTS).isEmpty() && blocks(h, GROUND + 1, Blocks.BEETROOTS).isEmpty(), "Field: " + result.message());
            h.assertTrue(count(companion, Items.WHEAT_SEEDS) == 1 && count(companion, Items.BEETROOT_SEEDS) == 2 && count(companion, Items.CARROT) == 3, "Bag: " + companion.getStoredItemsSummary());
            h.assertTrue(result.message().contains("Готово: посадил пшеницу на 4 грядках") && result.message().contains("на всё не хватило"), "Report: " + result.message());
        });
    }

    /** No seed in the bag: «все семена» is refused at once; «всю пшеницу» is the usual eight tiles, the seeds torn from the grass. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "farm")
    public static void withoutSeedsAllTheWheatIsTheUsualFieldFromTheGrass(GameTestHelper h) {
        ground(h); pond(h, 16, 16);
        for (BlockPos pos : blocks(h, GROUND, Blocks.GRASS_BLOCK)) h.setBlock(pos.above(), Blocks.SHORT_GRASS);
        CompanionEntity companion = spawn(h, 12, 12, 10, 10, 16);
        give(companion, new ItemStack(Items.IRON_HOE), new ItemStack(Items.CARROT, 2));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        CompanionActionResult refused = CompanionEvents.executeAction(player, "farm_crops", "seeds", 0);
        h.assertTrue(!refused.success() && refused.message().contains("Семян в сумке нет") && !companion.isWorking(), "Refusal: " + refused.message());
        order(h, companion, "farm_crops", "minecraft:wheat_seeds", 0);
        h.succeedWhen(() -> {
            String status = companion.getLastTaskResult();
            h.assertTrue(status.startsWith("Рву траву ради семян: ") && status.contains(" из 8."), "Status: " + status);
            CompanionEvents.executeAction(player, "stop", "", 1);
        });
    }

    /**
     * A hoe with three uses left and no wood anywhere: the job ends on the way for wood, and still says how much of the wheat is in the
     * ground, that the hoe broke, and that the carrots were not sown.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "farm")
    public static void aBrokenHoeWithNoWoodStillSaysWhatIsSown(GameTestHelper h) {
        ground(h); pond(h, 16, 16); CompanionHouseTests.noTrees(h);
        // A search radius that stays inside the arena: no tree of a neighbour test is his.
        CompanionEntity companion = spawn(h, 12, 12, 10, 10, 10);
        ItemStack hoe = new ItemStack(Items.WOODEN_HOE);
        hoe.setDamageValue(hoe.getMaxDamage() - 3);
        give(companion, hoe, new ItemStack(Items.WHEAT_SEEDS, 10), new ItemStack(Items.CARROT, 2));
        long id = order(h, companion, "farm_crops", "all", 0);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            String said = result.message();
            h.assertTrue(!result.success() && said.contains("Посадил пшеницу на 3 грядках") && said.contains(" из 10") && said.contains("Мотыга сломалась.")
                    && said.contains("Ещё не посадил морковь.") && said.contains("дерева"), "Report: " + said);
            h.assertTrue(result.evidence() != null && result.evidence().workId() == id && result.evidence().count() == 3, "Evidence: " + result.evidence());
            h.assertTrue(blocks(h, GROUND + 1, Blocks.WHEAT).size() == 3 && count(companion, Items.WHEAT_SEEDS) == 7 && count(companion, Items.CARROT) == 2, "Bag: " + companion.getStoredItemsSummary());
        });
    }

    /**
     * Three tiles for three wheat seeds, one of them covered on the way: the wheat ends one short. Two more tiles appear for the
     * beetroot, and the covered one is free again: the report keeps the wheat's shortfall, and the tile given up is not tried again.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "farm")
    public static void theShortfallAndTheTileGivenUpCarryOverToTheNextKind(GameTestHelper h) {
        ground(h); pond(h, 16, 16);
        List<BlockPos> soil = List.of(new BlockPos(12, GROUND, 16), new BlockPos(13, GROUND, 16), new BlockPos(14, GROUND, 16));
        for (BlockPos pos : blocks(h, GROUND, Blocks.GRASS_BLOCK)) if (!soil.contains(pos)) h.setBlock(pos, Blocks.STONE);
        CompanionEntity companion = spawn(h, 12, 12, 10, 10, 16);
        give(companion, new ItemStack(Items.IRON_HOE), new ItemStack(Items.WHEAT_SEEDS, 3), new ItemStack(Items.BEETROOT_SEEDS, 3));
        long id = order(h, companion, "farm_crops", "seeds", 0);
        BlockPos[] covered = {null};
        boolean[] freed = {false};
        h.onEachTick(() -> {
            if (covered[0] == null && !blocks(h, GROUND, Blocks.FARMLAND).isEmpty()) {
                covered[0] = soil.stream().filter(tile -> h.getBlockState(tile).is(Blocks.GRASS_BLOCK)).findFirst().orElseThrow();
                h.setBlock(covered[0].above(), Blocks.TORCH);
                h.setBlock(new BlockPos(14, GROUND, 15), Blocks.GRASS_BLOCK);
                h.setBlock(new BlockPos(14, GROUND, 17), Blocks.GRASS_BLOCK);
            }
            if (covered[0] != null && !freed[0] && farming(companion, "changed") == 1 && blocks(h, GROUND + 1, Blocks.WHEAT).size() == 2) {
                h.setBlock(covered[0].above(), Blocks.AIR);
                freed[0] = true;
            }
        });
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            String said = result.message();
            h.assertTrue(!result.success() && said.contains("всего 4 из 5"), "Report: " + said);
            h.assertTrue(freed[0] && h.getBlockState(covered[0]).is(Blocks.GRASS_BLOCK) && blocks(h, GROUND + 1, Blocks.BEETROOTS).size() == 2
                    && count(companion, Items.BEETROOT_SEEDS) == 1 && count(companion, Items.WHEAT_SEEDS) == 1, "Field: " + said);
        });
    }

    /** The phrases that are these orders and those that are not; the model may send 0 for the field, and for no other work of it. */
    @GameTest(template = "empty", batch = "farm")
    public static void allOfItIsSaidInWholePhrases(GameTestHelper h) {
        String[][] orders = {
                {"Посади всю пшеницу", "companion work farm_crops 0 minecraft:wheat_seeds"},
                {"посади весь картофель", "companion work farm_crops 0 minecraft:potato"},
                {"засади весь арбуз у воды", "companion work farm_crops 0 minecraft:melon_seeds"},
                {"посади все семена пшеницы", "companion work farm_crops 0 minecraft:wheat_seeds"},
                {"посади семена свёклы", "companion work farm_crops 8 minecraft:beetroot_seeds"},
                {"посади всю морковь, пожалуйста", "companion work farm_crops 0 minecraft:carrot"},
                {"посади все семена", "companion work farm_crops 0 seeds"},
                {"Олег, посади всё", "companion work farm_crops 0 all"},
                {"Пожалуйста, засади всё", "companion work farm_crops 0 all"},
                {"посади всё, пожалуйста, у воды", "companion work farm_crops 0 all"},
                {"посади пшеницу", "companion work farm_crops 8 minecraft:wheat_seeds"},
                {"посади, пожалуйста, пшеницу", "companion work farm_crops 8 minecraft:wheat_seeds"},
                {"посади 16 пшеницы", "companion work farm_crops 16 minecraft:wheat_seeds"}};
        for (String[] row : orders) h.assertValueEqual(CompanionLocalCommands.route(row[0], "Олег", List.of(), true), row[1], row[0]);
        for (String said : List.of("посади всё и иди домой", "посади всю пшеницу и собери урожай", "не сажай всё", "не надо, посади всё потом", "посади всё?", "посади семена", "посади все деревья"))
            h.assertTrue(CompanionLocalCommands.route(said, "Олег", List.of(), true) == null, "Taken for an order: " + said + " -> " + CompanionLocalCommands.route(said, "Олег", List.of(), true));
        var zero = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"farm_crops\",\"item\":\"minecraft:carrot\",\"count\":0}]"));
        h.assertTrue(zero.size() == 1 && zero.getFirst().count() == 0 && zero.getFirst().item().equals("minecraft:carrot"), "Model's zero: " + zero);
        String[][] several = {{"all", "all"}, {"any", "all"}, {"crops", "all"}, {"seeds", "seeds"}, {"minecraft:seeds", "seeds"}, {"", "minecraft:wheat_seeds"}};
        for (String[] row : several) {
            var step = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"farm_crops\",\"item\":\"" + row[0] + "\",\"count\":0}]"));
            h.assertValueEqual(step.getFirst().item(), row[1], "Model's zero of «" + row[0] + "»");
        }
        for (String bad : new String[]{"{\"action\":\"harvest_crops\",\"count\":0}", "{\"action\":\"farm_crops\",\"item\":\"seeds\",\"count\":4}", "{\"action\":\"farm_crops\",\"count\":-1}"}) {
            boolean rejected = false;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString("[" + bad + "]")); } catch (IllegalStateException expected) { rejected = true; }
            h.assertTrue(rejected, "Accepted: " + bad);
        }
        h.assertTrue(CompanionServerPlanPort.limitSeconds(zero.getFirst()) == 0
                && CompanionServerPlanPort.limitSeconds(new PlannedAction("farm_crops", 0, 16, "minecraft:carrot")) == CompanionServerPlanPort.WORK_LIMIT_SECONDS, "Plan limit");
        String words = CompanionDialogue.describeAll(List.of(new PlannedAction("farm_crops", 0, 0, "seeds")));
        h.assertTrue(words.contains("все семена") && !words.contains("грядок: 0"), "Steps in words: " + words);
        h.succeed();
    }

    /** A counter of the field in hand. */
    private static int farming(CompanionEntity companion, String counter) {
        try {
            var work = CompanionEntity.class.getDeclaredField("work"); work.setAccessible(true);
            var farming = work.get(companion).getClass().getDeclaredField("farming"); farming.setAccessible(true);
            var field = farming.get(work.get(companion)).getClass().getDeclaredField(counter); field.setAccessible(true);
            return field.getInt(farming.get(work.get(companion)));
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** The server's deadline of the work in hand, set {@code ticks} from now. */
    private static void shortDeadline(GameTestHelper h, CompanionEntity companion, int ticks) {
        try {
            var work = CompanionEntity.class.getDeclaredField("work"); work.setAccessible(true);
            var deadline = work.get(companion).getClass().getDeclaredField("deadline"); deadline.setAccessible(true);
            deadline.setLong(work.get(companion), h.getLevel().getGameTime() + ticks);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}
