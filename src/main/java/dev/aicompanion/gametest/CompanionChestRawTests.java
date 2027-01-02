package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * «Возьми железо и уголь из сундука» over a chest of raw iron (ticket 276, the game of 26.12): the raw metal stands in for the
 * ingots that are nowhere, ingots come first, and one thing not found does not call off the rest.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChestRawTests {
    private static final BlockPos PLAYER = new BlockPos(10, 1, 10);
    private static final BlockPos CHEST = new BlockPos(12, 1, 10);
    private static final BlockPos OTHER = new BlockPos(12, 1, 15);
    private static final String BOTH = "{\"action\":\"take_items\",\"item\":\"minecraft:iron_ingot\",\"count\":0},"
            + "{\"action\":\"take_items\",\"item\":\"minecraft:coal\",\"count\":0}";

    @GameTest(template = "empty", timeoutTicks = 600, batch = "chest_raw_stands_in")
    public static void rawIronStandsInForIngots(GameTestHelper h) {
        take(h, "возьми железо и уголь из сундука", BOTH, () -> {
            chest(h, CHEST, new ItemStack(Items.RAW_IRON, 12), new ItemStack(Items.COAL, 5));
        }, (c, said, outcome) -> {
            h.assertTrue(c.countItem(Items.RAW_IRON) == 12 && c.countItem(Items.COAL) == 5, "Not both taken: " + said);
            h.assertTrue(said.contains("сырое железо"), "Not told it is raw: " + said);
        });
    }

    /** Ingots farther off come before raw iron beside him. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "chest_raw_ingots_first")
    public static void ingotsComeFirst(GameTestHelper h) {
        take(h, "возьми железо и уголь из сундука", BOTH, () -> {
            chest(h, CHEST, new ItemStack(Items.RAW_IRON, 12), new ItemStack(Items.COAL, 5));
            chest(h, OTHER, new ItemStack(Items.IRON_INGOT, 3));
        }, (c, said, outcome) -> {
            h.assertTrue(c.countItem(Items.IRON_INGOT) == 3 && c.countItem(Items.RAW_IRON) == 0, "Ingots not first: " + said);
            h.assertTrue(c.countItem(Items.COAL) == 5 && !said.contains("сырое"), "Unexpected: " + said);
        });
    }

    /** The live game's way: he goes to look for ingots first, then comes back for the raw iron he passed by. */
    @GameTest(template = "empty", timeoutTicks = 900, batch = "chest_raw_after_home")
    public static void heComesBackForTheRawIronAfterTheTripHome(GameTestHelper h) {
        take(h, "возьми железо из сундука", "{\"action\":\"take_items\",\"item\":\"minecraft:iron_ingot\",\"count\":12}",
                () -> chest(h, CHEST, new ItemStack(Items.RAW_IRON, 12)), new BlockPos(30, 1, 30),
                (c, said, outcome) -> h.assertTrue(c.countItem(Items.RAW_IRON) == 12 && said.contains("сырое железо"), "Not taken or not told: " + said));
    }

    /** «Слитки» said: no raw iron for them, the coal beside it is taken all the same, and both are told. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "chest_raw_ingots_named")
    public static void oneThingNotFoundDoesNotCallOffTheRest(GameTestHelper h) {
        take(h, "возьми слитки железа и уголь из сундука", BOTH, () -> {
            chest(h, CHEST, new ItemStack(Items.RAW_IRON, 12), new ItemStack(Items.COAL, 5));
        }, (c, said, outcome) -> {
            h.assertTrue(c.countItem(Items.RAW_IRON) == 0 && c.countItem(Items.COAL) == 5, "Coal skipped or raw taken: " + said);
            h.assertTrue(said.contains("Железный слиток") || said.contains("Iron Ingot"), "The missing one not named: " + said);
        });
    }

    /** Words and plans that name what to take, or may spend it: no raw metal stands in (review of ticket 276). */
    @GameTest(template = "empty", batch = "chest_raw_words")
    public static void onlyABareMetalOfAPlanOfTakesMayBeRaw(GameTestHelper h) {
        var iron = step("take_items", "minecraft:iron_ingot", 0);
        var gold = step("take_items", "minecraft:gold_ingot", 0);
        Object[][] cases = {
                {"возьми железо из сундука", List.of(iron), 1}, {"возьми железо и золото", List.of(iron, gold), 2},
                {"возьми железо, сырое не бери", List.of(iron), 0}, {"возьми железо из сундука, сырое не трогай", List.of(iron), 0},
                {"возьми железо без сырого", List.of(iron), 0}, {"возьми железо, кроме сырого", List.of(iron), 0},
                {"возьми железо, но руду не бери", List.of(iron), 0}, {"возьми слитки железа и золота из сундука", List.of(iron, gold), 0},
                {"возьми железо слитками", List.of(iron), 0}, {"возьми железа 5 слитков", List.of(iron), 0},
                {"возьми железо, только слитки", List.of(iron), 0}, {"возьми железо именно в слитках", List.of(iron), 0},
                {"возьми слитки, сделаем меч из железа", List.of(iron), 0}, {"возьми готовое железо", List.of(iron), 0},
                {"возьми переплавленное железо из сундука", List.of(iron), 0}, {"возьми плавленое железо", List.of(iron), 0},
                {"забери железо из печи", List.of(iron), 0},
                {"забери железо", List.of(new PlannedAction("take_items", 0, 0, "minecraft:iron_ingot", "auto", "minecraft:blast_furnace")), 0},
                {"забери железо", List.of(new PlannedAction("take_items", 0, 0, "minecraft:iron_ingot", "auto", "minecraft:smoker")), 0},
                {"возьми 5 железа из сундука и дай мне", List.of(iron, step("give_items", "minecraft:iron_ingot", 5)), 0},
                {"возьми железо и сложи в бочку", List.of(iron, step("store_items", "minecraft:iron_ingot", 1)), 0},
                {"возьми железо и сделай кирку", List.of(iron, step("craft_item", "minecraft:iron_pickaxe", 1)), 0},
                {"возьми 128 железа из сундука", List.of(step("take_items", "minecraft:iron_ingot", 64), step("take_items", "minecraft:iron_ingot", 64)), 0}};
        List<String> wrong = new java.util.ArrayList<>();
        for (Object[] c : cases) {
            @SuppressWarnings("unchecked") var steps = (List<PlannedAction>) c[1];
            var plan = CompanionPlanRequirements.apply((String) c[0], new CompanionReply("Окей.", steps)).actions();
            long marked = plan.stream().filter(step -> PlannedAction.RAW_TOO.equals(step.slot())).count();
            if (marked != (int) c[2]) wrong.add("«" + c[0] + "» -> " + plan);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** 128 ingots are two stacks: the first one short stops the plan, as before. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "chest_raw_stacks")
    public static void aShortStackStopsTheStacksOfTheSameThing(GameTestHelper h) {
        take(h, "возьми 128 железа из сундука", "{\"action\":\"take_items\",\"item\":\"minecraft:iron_ingot\",\"count\":64},"
                + "{\"action\":\"take_items\",\"item\":\"minecraft:iron_ingot\",\"count\":64}",
                () -> chest(h, CHEST, new ItemStack(Items.IRON_INGOT, 40)), (c, said, outcome) -> {
                    h.assertTrue(c.countItem(Items.IRON_INGOT) == 40, "Not taken: " + said);
                    h.assertTrue(outcome.skipped().size() == 1, "The second stack was tried: " + outcome.report());
                });
    }

    /** Ingots he can see and not get at are no «none anywhere»: the raw iron stays, the reason is said. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "chest_raw_shut")
    public static void ingotsUnderAShutLidAreNotReplaced(GameTestHelper h) {
        take(h, "возьми 5 железа из сундука", "{\"action\":\"take_items\",\"item\":\"minecraft:iron_ingot\",\"count\":5}", () -> {
            chest(h, CHEST, new ItemStack(Items.IRON_INGOT, 20));
            h.setBlock(CHEST.above(), Blocks.STONE);
            chest(h, OTHER, new ItemStack(Items.RAW_IRON, 12));
        }, (c, said, outcome) -> h.assertTrue(c.countItem(Items.RAW_IRON) == 0 && said.contains("сверху блок"), "Replaced: " + said));
    }

    /** The whole spoken line: what was taken, what was not and why, with no coordinates. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "chest_raw_shut_said")
    public static void theReasonIsSpokenWithoutItsPlace(GameTestHelper h) {
        take(h, "возьми железо и уголь из сундука", BOTH, () -> {
            chest(h, CHEST, new ItemStack(Items.IRON_INGOT, 20));
            h.setBlock(CHEST.above(), Blocks.STONE);
            chest(h, OTHER, new ItemStack(Items.COAL, 12));
        }, (c, said, outcome) -> h.assertTrue(said.equals("Забрал 12 " + name("coal") + ". Не вышло: " + name("iron_ingot")
                + " — не могу достать вещи из сундука, его не открыть: сверху блок."), said));
    }

    /** The missing thing last: told the same way as when it is first. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "chest_raw_last")
    public static void theMissingThingLastIsToldAsFirst(GameTestHelper h) {
        take(h, "возьми уголь и слитки железа из сундука", "{\"action\":\"take_items\",\"item\":\"minecraft:coal\",\"count\":0},"
                + "{\"action\":\"take_items\",\"item\":\"minecraft:iron_ingot\",\"count\":0}",
                () -> chest(h, CHEST, new ItemStack(Items.COAL, 12)), (c, said, outcome) -> h.assertTrue(said.equals("Забрал 12 "
                        + name("coal") + ". Не вышло: " + name("iron_ingot") + " — в доступных сундуках больше нужных вещей нет."), said));
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "chest_raw_nothing")
    public static void nothingFoundNamesEveryThing(GameTestHelper h) {
        take(h, "возьми слитки железа и уголь из сундука", BOTH, () -> chest(h, CHEST, new ItemStack(Items.BREAD, 1)),
                (c, said, outcome) -> h.assertTrue(said.equals("Не вышло: " + name("iron_ingot") + ", " + name("coal")
                        + " — в доступных сундуках больше нужных вещей нет."), said));
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "chest_raw_part")
    public static void aPartKeepsItsNumber(GameTestHelper h) {
        take(h, "возьми 12 железа и 3 угля из сундука", "{\"action\":\"take_items\",\"item\":\"minecraft:iron_ingot\",\"count\":12},"
                + "{\"action\":\"take_items\",\"item\":\"minecraft:coal\",\"count\":3}",
                () -> chest(h, CHEST, new ItemStack(Items.RAW_IRON, 5), new ItemStack(Items.COAL, 12)),
                (c, said, outcome) -> h.assertTrue(said.contains("5 из 12 " + name("raw_iron")) && said.contains("3 " + name("coal"))
                        && said.contains("сырое железо"), said));
    }

    private static PlannedAction step(String type, String item, int count) { return new PlannedAction(type, 0, count, item); }

    private static String name(String id) { return "«" + CompanionDialogue.itemName("minecraft:" + id) + "»"; }

    /** The place in brackets goes from the spoken line together with its «у» (the game of 26.12: «из сундука у, его не открыть»). */
    @GameTest(template = "empty", batch = "chest_raw_spoken_place")
    public static void thePlaceGoesWithItsPreposition(GameTestHelper h) {
        String said = CompanionDialogue.speakable("Не могу достать вещи из сундука у (2984, 62, 2976), его не открыть: сверху блок.");
        h.assertTrue(said.equals("Не могу достать вещи из сундука, его не открыть: сверху блок."), said);
        said = CompanionDialogue.speakable("Вода выше площадки у 10, 64, -3. Подними фундамент.");
        h.assertTrue(said.equals("Вода выше площадки. Подними фундамент."), said);
        // A part given up in a longer plan: its reason is spoken without the place too.
        said = CompanionDialogue.summarize(List.of(step("follow", "", 1), step("take_items", "minecraft:iron_ingot", 0)),
                "Часть не вышла: «Железный слиток»: Не могу достать вещи из сундука у (1, 2, 3), его не открыть: сверху блок.\nИду за тобой.");
        h.assertTrue(said.contains("сверху блок") && !said.contains("1, 2, 3"), said);
        h.succeed();
    }

    private static void chest(GameTestHelper h, BlockPos at, ItemStack... stacks) {
        h.setBlock(at, Blocks.CHEST);
        Container chest = (Container) h.getBlockEntity(at);
        for (int slot = 0; slot < stacks.length; slot++) chest.setItem(slot, stacks[slot]);
    }

    private interface Check { void of(CompanionEntity c, String said, CompanionPlanRunner.Outcome outcome); }

    private static void take(GameTestHelper h, String words, String steps, Runnable scene, Check check) {
        take(h, words, steps, scene, null, check);
    }

    private static void take(GameTestHelper h, String words, String steps, Runnable scene, BlockPos home, Check check) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        scene.run();
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), PLAYER.getX() - 4, PLAYER.getY(), PLAYER.getZ() + 4);
        var player = h.makeMockServerPlayerInLevel();
        if (home != null) {
            var there = h.absolutePos(home);
            player.teleportTo(there.getX() + .5, there.getY(), there.getZ() + .5);
        }
        var p = h.absolutePos(PLAYER);
        if (home == null) player.teleportTo(p.getX() + .5, p.getY(), p.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        if (home != null) h.assertTrue(CompanionEvents.executeAction(player, "set_home", "", 1).success(), "Home not taken");
        player.teleportTo(p.getX() + .5, p.getY(), p.getZ() + .5);
        var plan = CompanionPlanRequirements.apply(words, CompanionPlanCodec.decode(JsonParser.parseString(
                "{\"content\":\"Окей.\",\"tool_calls\":[{\"function\":{\"name\":\"queue_companion_plan\",\"arguments\":{\"steps\":["
                        + steps + "]}}}]}").getAsJsonObject())).actions();
        var result = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-raw", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for the plan");
            check.of(c, CompanionDialogue.summarize(plan, result.join().report()), result.join());
        });
    }
}
