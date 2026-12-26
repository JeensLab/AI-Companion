package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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
        }, (c, said) -> {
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
        }, (c, said) -> {
            h.assertTrue(c.countItem(Items.IRON_INGOT) == 3 && c.countItem(Items.RAW_IRON) == 0, "Ingots not first: " + said);
            h.assertTrue(c.countItem(Items.COAL) == 5 && !said.contains("сырое"), "Unexpected: " + said);
        });
    }

    /** The live game's way: he goes to look for ingots first, then comes back for the raw iron he passed by. */
    @GameTest(template = "empty", timeoutTicks = 900, batch = "chest_raw_after_home")
    public static void heComesBackForTheRawIronAfterTheTripHome(GameTestHelper h) {
        take(h, "возьми железо из сундука", "{\"action\":\"take_items\",\"item\":\"minecraft:iron_ingot\",\"count\":12}",
                () -> chest(h, CHEST, new ItemStack(Items.RAW_IRON, 12)), new BlockPos(30, 1, 30),
                (c, said) -> h.assertTrue(c.countItem(Items.RAW_IRON) == 12 && said.contains("сырое железо"), "Not taken or not told: " + said));
    }

    /** «Слитки» said: no raw iron for them, the coal beside it is taken all the same, and both are told. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "chest_raw_ingots_named")
    public static void oneThingNotFoundDoesNotCallOffTheRest(GameTestHelper h) {
        take(h, "возьми слитки железа и уголь из сундука", BOTH, () -> {
            chest(h, CHEST, new ItemStack(Items.RAW_IRON, 12), new ItemStack(Items.COAL, 5));
        }, (c, said) -> {
            h.assertTrue(c.countItem(Items.RAW_IRON) == 0 && c.countItem(Items.COAL) == 5, "Coal skipped or raw taken: " + said);
            h.assertTrue(said.contains("Железный слиток") || said.contains("Iron Ingot"), "The missing one not named: " + said);
        });
    }

    /** The place in brackets goes from the spoken line together with its «у» (the game of 26.12: «из сундука у, его не открыть»). */
    @GameTest(template = "empty", batch = "chest_raw_spoken_place")
    public static void thePlaceGoesWithItsPreposition(GameTestHelper h) {
        String said = CompanionDialogue.speakable("Не могу достать вещи из сундука у (2984, 62, 2976), его не открыть: сверху блок.");
        h.assertTrue(said.equals("Не могу достать вещи из сундука, его не открыть: сверху блок."), said);
        said = CompanionDialogue.speakable("Вода выше площадки у 10, 64, -3. Подними фундамент.");
        h.assertTrue(said.equals("Вода выше площадки. Подними фундамент."), said);
        h.succeed();
    }

    private static void chest(GameTestHelper h, BlockPos at, ItemStack... stacks) {
        h.setBlock(at, Blocks.CHEST);
        Container chest = (Container) h.getBlockEntity(at);
        for (int slot = 0; slot < stacks.length; slot++) chest.setItem(slot, stacks[slot]);
    }

    private interface Check { void of(CompanionEntity c, String said); }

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
        var result = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-raw", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone(), "Waiting for the plan");
            check.of(c, CompanionDialogue.summarize(plan, result.join().report()));
        });
    }
}
