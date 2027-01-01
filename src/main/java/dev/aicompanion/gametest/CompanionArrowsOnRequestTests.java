package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.CompletableFuture;

/** «Сделай/принеси N стрел» (ticket 38): obtain_item + give_items, no new action; what is missing is named, his own arrows stay his. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionArrowsOnRequestTests {
    private static final int GROUND = 5;
    private static final String BRING = "[{\"action\":\"obtain_item\",\"item\":\"minecraft:arrow\",\"count\":16},{\"action\":\"give_items\",\"item\":\"minecraft:arrow\",\"count\":16}]";

    /** Sticks, feathers and flint in the bag: sixteen arrows are made and tossed to the player, the materials are spent. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void sixteenArrowsFromTheBagAreHandedOver(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.STICK, 4));
        c.setItem(1, new ItemStack(Items.FEATHER, 4));
        c.setItem(2, new ItemStack(Items.FLINT, 4));
        c.setItem(3, new ItemStack(Items.CRAFTING_TABLE));
        var future = run(c, BRING);
        ServerPlayer owner = owner(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally() && !c.isWorking(), "Still working: " + c.getLastTaskResult());
            h.assertTrue(atPlayer(h, owner, Items.ARROW) == 16 && count(c, Items.ARROW) == 0, "Arrows at the player " + atPlayer(h, owner, Items.ARROW) + ", with him " + count(c, Items.ARROW) + ": " + future.join().report());
            h.assertTrue(count(c, Items.STICK) == 0 && count(c, Items.FEATHER) == 0 && count(c, Items.FLINT) == 0, "Materials not spent");
        });
    }

    /** No feathers in the bag and no chicken about: he says what is missing, makes nothing and gives nothing. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void noFeathersAndNoChickensIsSaidAloud(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.STICK, 4));
        c.setItem(2, new ItemStack(Items.FLINT, 4));
        c.setItem(3, new ItemStack(Items.CRAFTING_TABLE));
        var future = run(c, BRING);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally() && !c.isWorking(), "Still working: " + c.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(report.contains("куриц") && count(c, Items.ARROW) == 0, "Report: " + report);
            h.assertTrue(count(c, Items.STICK) == 4 && count(c, Items.FLINT) == 4, "Materials touched");
        });
    }

    /** Handed over from under his own bow (the step gives what the order names: the bag he already has counts): the gift is made up to what was asked, and he says how few are left for the bow. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void givingArrowsFromUnderHisBowSaysHowManyAreLeft(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.BOW));
        c.setItem(1, new ItemStack(Items.ARROW, 10));
        c.setItem(2, new ItemStack(Items.STICK, 4));
        c.setItem(3, new ItemStack(Items.FEATHER, 4));
        c.setItem(4, new ItemStack(Items.FLINT, 4));
        c.setItem(5, new ItemStack(Items.CRAFTING_TABLE));
        var future = run(c, BRING);
        ServerPlayer owner = owner(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally() && !c.isWorking(), "Still working: " + c.getLastTaskResult());
            h.assertTrue(atPlayer(h, owner, Items.ARROW) == 16 && count(c, Items.ARROW) == 2
                    && future.join().report().contains("Для лука у меня осталось стрел: 2."), "At the player " + atPlayer(h, owner, Items.ARROW) + ", his " + count(c, Items.ARROW) + ": " + future.join().report());
        });
    }

    /** «Принеси 100 стрел» with 128 in the bag: the split order counts the bag and hands over a hundred (review). */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aHundredArrowsFromTheBagAreHandedOver(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.ARROW, 64));
        c.setItem(1, new ItemStack(Items.ARROW, 64));
        var future = run(c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:arrow\",\"count\":100},{\"action\":\"give_items\",\"item\":\"minecraft:arrow\",\"count\":100}]");
        ServerPlayer owner = owner(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally() && !c.isWorking(), "Still working: " + c.getLastTaskResult());
            h.assertTrue(atPlayer(h, owner, Items.ARROW) == 100 && count(c, Items.ARROW) == 28,
                    "At the player " + atPlayer(h, owner, Items.ARROW) + ", his " + count(c, Items.ARROW) + ": " + future.join().report());
        });
    }

    /** «Принеси 16 стрел и 3 хлеба» with 64 and 10 in the bag: two hand-overs behind two obtains both count the bag (review). */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void arrowsAndBreadFromTheBagAreBothHandedOver(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.ARROW, 64));
        c.setItem(1, new ItemStack(Items.BREAD, 10));
        var future = run(c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:arrow\",\"count\":16},{\"action\":\"obtain_item\",\"item\":\"minecraft:bread\",\"count\":3},{\"action\":\"give_items\",\"item\":\"minecraft:arrow\",\"count\":16},{\"action\":\"give_items\",\"item\":\"minecraft:bread\",\"count\":3}]");
        ServerPlayer owner = owner(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally() && !c.isWorking(), "Still working: " + c.getLastTaskResult());
            h.assertTrue(atPlayer(h, owner, Items.ARROW) == 16 && atPlayer(h, owner, Items.BREAD) == 3
                    && count(c, Items.ARROW) == 48 && count(c, Items.BREAD) == 7,
                    "At the player arrows " + atPlayer(h, owner, Items.ARROW) + ", bread " + atPlayer(h, owner, Items.BREAD)
                            + "; his arrows " + count(c, Items.ARROW) + ", bread " + count(c, Items.BREAD) + ": " + future.join().report());
        });
    }

    /** «Принеси 10 брёвен»: plan obtain_item oak_log + give_items logs, twenty oak logs in the bag — the logs alias is the same log (review note). */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void tenOakLogsAreHandedOverForGiveLogs(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.OAK_LOG, 20));
        var future = run(c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:oak_log\",\"count\":10},{\"action\":\"give_items\",\"item\":\"logs\",\"count\":10}]");
        ServerPlayer owner = owner(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally() && !c.isWorking(), "Still working: " + c.getLastTaskResult());
            h.assertTrue(atPlayer(h, owner, Items.OAK_LOG) == 10 && count(c, Items.OAK_LOG) == 10,
                    "At the player " + atPlayer(h, owner, Items.OAK_LOG) + ", his " + count(c, Items.OAK_LOG) + ": " + future.join().report());
        });
    }

    /** «Принеси 3 хлеба» with ten in the bag: the hand-over takes three from the bag, not three new loaves (review 2). */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void threeBreadFromTheBagAreHandedOver(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.BREAD, 10));
        var future = run(c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:bread\",\"count\":3},{\"action\":\"give_items\",\"item\":\"minecraft:bread\",\"count\":3}]");
        ServerPlayer owner = owner(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally() && !c.isWorking(), "Still working: " + c.getLastTaskResult());
            h.assertTrue(atPlayer(h, owner, Items.BREAD) == 3 && count(c, Items.BREAD) == 7,
                    "At the player " + atPlayer(h, owner, Items.BREAD) + ", his " + count(c, Items.BREAD) + ": " + future.join().report());
        });
    }


    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    private static int atPlayer(GameTestHelper h, ServerPlayer owner, Item item) {
        return owner.getInventory().countItem(item) + h.getLevel().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(6), e -> e.getItem().is(item))
                .stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            if (y <= GROUND) h.setBlock(new BlockPos(x, y, z), y == 0 || border ? Blocks.BEDROCK : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.DIRT);
            else h.setBlock(new BlockPos(x, y, z), border ? Blocks.BEDROCK : Blocks.AIR);
        }
    }

    private static CompanionEntity spawn(GameTestHelper h, int x, int z) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, GROUND + 1, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x + 3, GROUND + 1, z + 3));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16);
        return c;
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> run(CompanionEntity c, String json) {
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString(json));
        return CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(c.level().getServer()), c.getOwnerId(), "gametest-arrows", () -> false));
    }

    private static int count(CompanionEntity c, Item item) {
        int count = c.getMainHandItem().is(item) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
