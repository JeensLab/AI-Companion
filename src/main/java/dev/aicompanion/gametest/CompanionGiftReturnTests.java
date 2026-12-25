package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** «Накопай мне камня» cut short by an urgent order: the dig and its hand-over come back together, as a dig of one step does. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGiftReturnTests {
    /** «Иди сюда» in the middle of the dig: he comes, then goes back by himself, digs the rest and hands all of it over, once. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void calledAwayHeStillDigsAndHandsOver(GameTestHelper h) {
        CompanionEntity c = digger(h);
        CompanionParkLink link = order(h, c);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(carried(c) >= 2, "Not digging: " + state(h, c)))
                .thenExecute(() -> urgent(h, c, link, "companion come"))
                .thenWaitUntil(() -> h.assertTrue(given(h, c) == 6, "Not handed over by himself: " + state(h, c)))
                .thenIdle(100)
                .thenExecute(() -> h.assertTrue(!c.isWorking() && given(h, c) == 6 && carried(c) == 0 && veinLeft(h) == 4, "Not once and whole: " + state(h, c)))
                .thenSucceed();
    }

    /** «Иди сюда» while he carries it over: he comes and then still hands it over. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void calledAwayOnTheWayToGiveHeStillGives(GameTestHelper h) {
        CompanionEntity c = digger(h);
        CompanionParkLink link = order(h, c);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(c.workPhase().startsWith("GIVE"), "Not on the way yet: " + state(h, c)))
                .thenExecute(() -> {
                    h.assertTrue(carried(c) == 6, "Called too late: " + state(h, c));
                    urgent(h, c, link, "companion come");
                })
                .thenWaitUntil(() -> h.assertTrue(!c.isWorking() && given(h, c) == 6 && carried(c) == 0, "Not given after the call: " + state(h, c)))
                .thenSucceed();
    }

    /** After «стой» and a world entered again the dig still waits for him to be called on, and ends with the hand-over. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void afterAReloadTheHandOverIsStillOwed(GameTestHelper h) {
        CompanionEntity c = digger(h);
        CompanionParkLink link = order(h, c);
        int[] vein = {0};
        stopped(h, c, link).thenExecute(() -> {
                    c.load(c.saveWithoutId(new CompoundTag()));
                    vein[0] = veinLeft(h);
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertTrue(!c.isWorking() && veinLeft(h) == vein[0] && vein[0] > 4, "He went on while told to stay: " + state(h, c));
                    command(h, c, "companion follow");
                })
                .thenWaitUntil(() -> h.assertTrue(!c.isWorking() && given(h, c) == 6 && carried(c) == 0 && veinLeft(h) == 4,
                        "Not handed over after the reload: " + state(h, c)))
                .thenSucceed();
    }

    /** «Продолжай» with another order waiting behind: the dig, the hand-over, then that order. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void goOnDigsHandsOverAndTakesTheOrderInLine(GameTestHelper h) {
        CompanionEntity c = digger(h);
        CompanionParkLink link = order(h, c);
        link.submit(List.of(new PlannedAction("gather_stone", 0, 1)), "gift-line", () -> false);
        stopped(h, c, link).thenExecute(() -> link.submit(List.of(new PlannedAction("goal_resume", 0, 1, "")), "gift-go-on", () -> false))
                .thenWaitUntil(() -> h.assertTrue(!c.isWorking() && given(h, c) == 6 && carried(c) == 1 && veinLeft(h) == 3,
                        "Not dug, given and dug on: " + state(h, c)))
                .thenSucceed();
    }

    /** «Стоп» takes the dig and the hand-over with it, also over a reload: «за мной» brings neither back. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aStopDropsTheDigAndTheHandOver(GameTestHelper h) {
        droppedBy(h, c -> command(h, c, "companion stop"), 0);
    }

    /** So does another order of work: it alone is done. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void anotherOrderDropsTheDigAndTheHandOver(GameTestHelper h) {
        droppedBy(h, c -> h.assertTrue(CompanionEvents.executeAction(owner(h, c), "gather_stone", "", 1).success(), "The other order was refused"), 1);
    }

    private static void droppedBy(GameTestHelper h, java.util.function.Consumer<CompanionEntity> order, int dug) {
        CompanionEntity c = digger(h);
        CompanionParkLink link = order(h, c);
        int[] vein = {0};
        stopped(h, c, link).thenExecute(() -> {
                    vein[0] = veinLeft(h);
                    order.accept(c);
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    c.load(c.saveWithoutId(new CompoundTag()));
                    command(h, c, "companion follow");
                })
                .thenIdle(200)
                .thenExecute(() -> h.assertTrue(!c.isWorking() && given(h, c) == 0 && veinLeft(h) == vein[0] - dug, "The dropped order came back: " + state(h, c)))
                .thenSucceed();
    }

    /** «Стой» after two stones, as the chat says it: the queue is cancelled as urgent, then the command; then the rest of the plan is put aside. */
    private static net.minecraft.gametest.framework.GameTestSequence stopped(GameTestHelper h, CompanionEntity c, CompanionParkLink link) {
        return h.startSequence().thenWaitUntil(() -> h.assertTrue(carried(c) >= 2, "Not digging: " + state(h, c)))
                .thenExecute(() -> urgent(h, c, link, "companion stay"))
                .thenIdle(60);
    }

    private static CompanionParkLink order(GameTestHelper h, CompanionEntity c) {
        CompanionParkLink link = link(h, c);
        var plan = CompanionLocalCommands.actions(CompanionLocalCommands.route("накопай мне 6 камня", "Олег", List.of(), true));
        h.assertTrue(plan.size() == 2 && "give_items".equals(plan.getLast().type()), "Not a dig and a hand-over: " + plan);
        link.submit(plan, "gift-order", () -> false);
        return link;
    }

    private static void urgent(GameTestHelper h, CompanionEntity c, CompanionParkLink link, String command) {
        link.cancelAll(false, false, true);
        command(h, c, command);
    }

    private static CompanionParkLink link(GameTestHelper h, CompanionEntity c) {
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), c.getOwnerId());
        return link;
    }

    /** A vein of ten stones on bedrock and a stone pickaxe; the player in the corner of the yard. */
    private static CompanionEntity digger(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int z = 16; z < 26; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), new BlockPos(16, 1, 16));
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(11, 1, 11));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(24);
        c.setLifestyle(false, false);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        return c;
    }

    private static void command(GameTestHelper h, CompanionEntity c, String command) {
        var player = owner(h, c);
        player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    private static int veinLeft(GameTestHelper h) {
        int left = 0;
        for (int z = 16; z < 26; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.STONE)) left++;
        return left;
    }

    /** What reached the player: in his inventory, still in the air or lying at his feet. */
    private static int given(GameTestHelper h, CompanionEntity c) {
        return owner(h, c).getInventory().countItem(Items.COBBLESTONE) + h.getLevel()
                .getEntitiesOfClass(ItemEntity.class, owner(h, c).getBoundingBox().inflate(8), drop -> drop.getItem().is(Items.COBBLESTONE)).stream().mapToInt(drop -> drop.getItem().getCount()).sum();
    }

    private static int carried(CompanionEntity c) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.COBBLESTONE)) count += c.getItem(slot).getCount();
        return count;
    }

    private static String state(GameTestHelper h, CompanionEntity c) {
        return "given " + given(h, c) + ", carried " + carried(c) + ", vein " + veinLeft(h) + ", " + c.workPhase() + ", " + c.getLastTaskResult();
    }
}
