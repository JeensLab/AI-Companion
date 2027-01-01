package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** An order for planks never takes them out of a build (432); «все» and a big «сломай все» do what was said. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNotTheHouseTests {
    private static final int SIDE = 48, TOP = 24, GROUND = 5, FEET = GROUND + 1;
    private static final int HOME_X = 20, HOME_Z = 16;
    private static final Function<Item, String> RU = item -> item == Items.OAK_PLANKS ? "Дубовые доски"
            : item == Items.OAK_FENCE ? "Дубовый забор" : new ItemStack(item).getHoverName().getString();

    /** The planks that lie about him are picked up; the ones in the player's house stay. */
    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void lyingPlanksAreTakenAndTheHouseStays(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawn(h);
        List<BlockPos> house = house(h, c);
        var drop = h.spawnItem(Items.OAK_PLANKS, HOME_X + 2.5f, FEET, HOME_Z - 2.5f);
        drop.setItem(new ItemStack(Items.OAK_PLANKS, 24));
        var future = say(h, c, "добудь 20 дубовых досок");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = future.join().report();
            for (BlockPos pos : house) h.assertTrue(h.getBlockState(pos).is(Blocks.OAK_PLANKS), "The house was taken apart: " + report);
            h.assertTrue(count(c, Items.OAK_PLANKS) >= 20, "The lying planks were not taken (" + count(c, Items.OAK_PLANKS) + "): " + report);
        });
    }

    /** Nothing lies and no tree stands: the house stays and he says why there is nothing to take. */
    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void noPlanksButTheHouseIsSaid(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawn(h);
        List<BlockPos> house = house(h, c);
        var future = say(h, c, "принеси 20 дубовых досок");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = future.join().report();
            for (BlockPos pos : house) h.assertTrue(h.getBlockState(pos).is(Blocks.OAK_PLANKS), "The house was taken apart: " + report);
            h.assertTrue(report.contains("постройк"), "The build is not named as the only place: " + report);
        });
    }

    /** «Все» in a words-only reply adds no order of one: the model's own answer stays. */
    @GameTest(template = "empty")
    public static void allWordsAddNoObtainOfOne(GameTestHelper h) {
        for (String phrase : List.of("добудь все дубовые доски", "принеси все дубовые доски", "принеси всю шерсть",
                "добудь весь дубовый забор", "накопай всё стекло")) {
            var reply = CompanionPlanRequirements.apply(phrase, new CompanionReply("Хорошо", List.of()), RU);
            h.assertTrue(reply.actions().isEmpty(), "«" + phrase + "» got a step: " + reply.actions());
        }
        h.succeed();
    }

    /** More than a stack of fences stands: «сломай все заборы» breaks them all, in stacks. */
    @GameTest(template = "way_wide", timeoutTicks = 20000)
    public static void allFencesOverAStackAreBroken(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_AXE));
        List<BlockPos> fences = new ArrayList<>();
        for (int z = 4; z <= 10; z += 3) for (int x = -10; x < 14; x++) {
            BlockPos pos = new BlockPos(HOME_X + x, FEET, HOME_Z + z);
            placedByPlayer(h, c, pos, Blocks.OAK_FENCE);
            fences.add(pos);
        }
        var future = say(h, c, "сломай все заборы");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = future.join().report();
            long left = fences.stream().filter(pos -> !h.getBlockState(pos).isAir()).count();
            h.assertTrue(left == 0, left + " fences left: " + report);
            h.assertTrue(!report.contains("-1"), "A «-1» reached the player: " + report);
        });
    }

    /** The breaking is said: five of the standing ones are broken, no more. */
    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void toldToBreakPlanksHeBreaksTheStandingOnes(GameTestHelper h) { breaks(h, "сломай 5 дубовых досок", 5); }

    /** «Сломай дубовые доски» breaks one, as on main. */
    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void toldToBreakOakPlanksHeBreaksOne(GameTestHelper h) { breaks(h, "сломай дубовые доски", 1); }

    /** The model's plan for a breaking order takes the standing ones; for «добудь» it stays as it is. */
    @GameTest(template = "empty")
    public static void theModelsPlanKeepsTheBreakingSaid(GameTestHelper h) {
        var step = new dev.aicompanion.client.PlannedAction("obtain_item", 0, 5, "minecraft:oak_planks");
        for (String phrase : List.of("сломай 5 досок", "Олег, разбери-ка вон те доски", "добудь 5 досок", "не ломай дом, добудь 5 досок", "сломай дверь и добудь 5 досок")) {
            String slot = CompanionPlanRequirements.apply(phrase, new CompanionReply("Хорошо", List.of(step)), RU).actions().getFirst().slot();
            boolean breaking = !phrase.contains("добудь");
            h.assertTrue(breaking == "standing".equals(slot), "«" + phrase + "» got the slot " + slot);
        }
        h.succeed();
    }

    private static void breaks(GameTestHelper h, String phrase, int count) {
        flat(h);
        CompanionEntity c = spawn(h);
        List<BlockPos> house = house(h, c);
        var future = say(h, c, phrase);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = future.join().report();
            long gone = house.stream().filter(pos -> h.getBlockState(pos).isAir()).count();
            h.assertTrue(gone == count, gone + " blocks are broken: " + report);
            h.assertTrue(count(c, Items.OAK_PLANKS) == count, "In the bag " + count(c, Items.OAK_PLANKS) + ": " + report);
        });
    }

    private static List<BlockPos> house(GameTestHelper h, CompanionEntity c) {
        c.setItem(0, new ItemStack(Items.DIAMOND_AXE));
        List<BlockPos> walls = new ArrayList<>();
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) for (int y = 0; y < 2; y++)
            if ((x == 0 || x == 3 || z == 0 || z == 3) && !(x == 0 && z == 1)) {
                BlockPos pos = new BlockPos(HOME_X + 5 + x, FEET + y, HOME_Z + 3 + z);
                placedByPlayer(h, c, pos, Blocks.OAK_PLANKS);
                walls.add(pos);
            }
        return walls;
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> say(GameTestHelper h, CompanionEntity c, String phrase) {
        String command = CompanionLocalCommands.route(phrase, "Олег", RU);
        h.assertTrue(command != null, "«" + phrase + "» went to the model");
        return CompanionPlanRunner.run(CompanionLocalCommands.actions(command),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-not-the-house", () -> false));
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), HOME_X, FEET, HOME_Z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(HOME_X - 2, FEET, HOME_Z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        c.setLifestyle(false, false);
        return c;
    }

    private static void flat(GameTestHelper h) {
        for (int x = 0; x < SIDE; x++) for (int z = 0; z < SIDE; z++) for (int y = 0; y < TOP; y++) {
            boolean border = x == 0 || x == SIDE - 1 || z == 0 || z == SIDE - 1;
            h.setBlock(new BlockPos(x, y, z), y == 0 || border ? Blocks.BEDROCK
                    : y == GROUND ? Blocks.GRASS_BLOCK : y < GROUND ? Blocks.DIRT : Blocks.AIR);
        }
    }

    /** A real placement by the player: the event the game fires (CompanionEvents.onBlockPlaced). */
    private static void placedByPlayer(GameTestHelper h, CompanionEntity c, BlockPos cell, Block block) {
        h.setBlock(cell, block);
        var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(cell)),
                Blocks.GRASS_BLOCK.defaultBlockState(), player));
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }
}
