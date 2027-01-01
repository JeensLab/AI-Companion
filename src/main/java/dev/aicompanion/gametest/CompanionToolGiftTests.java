package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionAbilities;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionToolGift;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Ticket 77: a tool the player throws to him is used, kept as a spare or thrown back; «дай кирку» gives the spare. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionToolGiftTests {
    /** Long enough for the pick-up and the judgement after it. */
    private static final int JUDGED = 100;

    /** The third pickaxe, worse than his best, goes back to the player's feet with one line, and stays there. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void theThirdWorsePickaxeIsThrownBack(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        int lines = c.autonomyLineSerial();
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> {
            h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 0 && atGiver(h, c, Items.WOODEN_PICKAXE) == 1, "Not thrown back to the player: " + state(h, c, Items.WOODEN_PICKAXE)
                    + ", at the giver " + atGiver(h, c, Items.WOODEN_PICKAXE));
            h.assertTrue(his(c, Items.IRON_PICKAXE) == 1 && his(c, Items.STONE_PICKAXE) == 1, "His own went: " + c.getStoredItemsSummary());
            h.assertTrue(c.autonomyLineSerial() == lines + 1 && c.autonomyLine().contains("назад"), "Not one line why: " + c.autonomyLine());
        }).thenIdle(100).thenExecute(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 0, "Picked the returned one up again")).thenSucceed();
    }

    /** A better one is taken into use, a worse second one is a spare: both kept, a line each. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aBetterOneIsUsedAndASecondIsASpare(GameTestHelper h) {
        CompanionEntity better = setup(h);
        better.setItem(0, new ItemStack(Items.STONE_AXE));
        int lines = better.autonomyLineSerial();
        gift(h, better, owner(h, better), new ItemStack(Items.IRON_AXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> {
            h.assertTrue(his(better, Items.IRON_AXE) == 1 && his(better, Items.STONE_AXE) == 1, "Not kept: " + better.getStoredItemsSummary());
            h.assertTrue(better.autonomyLineSerial() == lines + 1 && better.autonomyLine().contains("в дело"), "No line: " + better.autonomyLine());
            for (int slot = 0; slot < better.getContainerSize(); slot++) if (better.getItem(slot).is(Items.STONE_AXE)) better.setItem(slot, ItemStack.EMPTY);
            gift(h, better, owner(h, better), new ItemStack(Items.WOODEN_AXE));
        }).thenIdle(JUDGED).thenExecute(() -> {
            h.assertTrue(his(better, Items.WOODEN_AXE) == 1 && his(better, Items.IRON_AXE) == 1, "Spare not kept: " + state(h, better, Items.WOODEN_AXE));
            h.assertTrue(better.autonomyLineSerial() == lines + 2 && better.autonomyLine().contains("запас"), "No line: " + better.autonomyLine());
        }).thenSucceed();
    }

    /** A pile thrown at once: the two best stay, the rest go back, one line for all of it, nothing lost or doubled. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aPileGetsOneLineAndTheTwoBestStay(GameTestHelper h) {
        CompanionEntity c = setup(h);
        int lines = c.autonomyLineSerial();
        for (Item item : List.of(Items.WOODEN_SWORD, Items.IRON_SWORD, Items.WOODEN_SWORD, Items.STONE_SWORD)) gift(h, c, owner(h, c), new ItemStack(item));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> {
            h.assertTrue(his(c, Items.IRON_SWORD) == 1 && his(c, Items.STONE_SWORD) == 1 && his(c, Items.WOODEN_SWORD) == 0,
                    "Kept the wrong ones: " + c.getStoredItemsSummary() + " hand " + c.getMainHandItem());
            h.assertTrue(lying(h, c, Items.WOODEN_SWORD) == 2, "Not both back: " + state(h, c, Items.WOODEN_SWORD));
            h.assertTrue(c.autonomyLineSerial() == lines + 1, "Lines: " + (c.autonomyLineSerial() - lines));
        }).thenSucceed();
    }

    /** An enchanted or a named third one is never thrown; a nearly broken one is, being the worse. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void enchantedAndNamedStayANearlyBrokenOneGoes(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setItem(0, new ItemStack(Items.IRON_SHOVEL));
        c.setItem(1, new ItemStack(Items.IRON_SHOVEL));
        ItemStack named = new ItemStack(Items.WOODEN_SHOVEL);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Дедова"));
        ItemStack enchanted = new ItemStack(Items.GOLDEN_HOE);
        enchanted.enchant(h.getLevel().registryAccess().holderOrThrow(Enchantments.UNBREAKING), 1);
        c.setItem(2, new ItemStack(Items.IRON_HOE));
        c.setItem(3, new ItemStack(Items.IRON_HOE));
        ItemStack worn = new ItemStack(Items.IRON_SHOVEL);
        worn.setDamageValue(worn.getMaxDamage() - 1);
        gift(h, c, owner(h, c), named);
        gift(h, c, owner(h, c), enchanted);
        gift(h, c, owner(h, c), worn);
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> {
            h.assertTrue(his(c, Items.WOODEN_SHOVEL) == 1 && his(c, Items.GOLDEN_HOE) == 1, "Threw a named or enchanted one: " + c.getStoredItemsSummary());
            h.assertTrue(his(c, Items.IRON_SHOVEL) == 2 && lying(h, c, Items.IRON_SHOVEL) == 1, "Kept the nearly broken third: " + state(h, c, Items.IRON_SHOVEL));
        }).thenSucceed();
    }

    /** Better than the weaker of his two: kept, nothing goes back, the old one neither. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aThirdBetterThanTheWeakerIsKept(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, new ItemStack(Items.WOODEN_PICKAXE));
        int lines = c.autonomyLineSerial();
        gift(h, c, owner(h, c), new ItemStack(Items.STONE_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> {
            h.assertTrue(his(c, Items.STONE_PICKAXE) == 1 && his(c, Items.WOODEN_PICKAXE) == 1 && lying(h, c, Items.STONE_PICKAXE) == 0,
                    "Not kept: " + state(h, c, Items.STONE_PICKAXE));
            h.assertTrue(c.autonomyLineSerial() == lines + 1 && c.autonomyLine().contains("запас"), "No line: " + c.autonomyLine());
        }).thenSucceed();
    }

    /** Lava between them: a toss could drop into it. He waits and keeps it. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void overLavaHeThrowsNothing(GameTestHelper h) {
        CompanionEntity c = setup(h);
        for (int z = 7; z <= 13; z++) h.setBlock(new BlockPos(11, 0, z), Blocks.LAVA);
        keptSilently(h, c, owner(h, c));
    }

    /** The giver 5-6 blocks off behind a lava strip. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void farBehindLavaHeThrowsNothing(GameTestHelper h) {
        CompanionEntity c = setup(h);
        for (int z = 7; z <= 13; z++) h.setBlock(new BlockPos(13, 0, z), Blocks.LAVA);
        move(h, owner(h, c), 16.0, 1);
        keptSilently(h, c, owner(h, c));
    }

    /** The giver on a ledge three blocks up: the tool would not reach them. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void upOnALedgeHeThrowsNothing(GameTestHelper h) {
        CompanionEntity c = setup(h);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(12, y, 10), Blocks.STONE);
        move(h, owner(h, c), 12.5, 4);
        keptSilently(h, c, owner(h, c));
    }

    /** No room in the giver's bag: it would lie there until it is gone. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void theGiversFullBagKeepsItWithHim(GameTestHelper h) {
        CompanionEntity c = setup(h);
        var items = owner(h, c).getInventory().items;
        for (int slot = 0; slot < items.size(); slot++) items.set(slot, new ItemStack(Items.COBBLESTONE, 64));
        keptSilently(h, c, owner(h, c));
    }

    /** The player within reach again only after the ten seconds: it is his by then. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void backAfterTenSecondsNothingIsThrown(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        ServerPlayer player = owner(h, c);
        c.setFollowing(false);
        gift(h, c, player, new ItemStack(Items.WOODEN_PICKAXE));
        move(h, player, 20.0, 1);
        h.startSequence().thenIdle(260).thenExecute(() -> move(h, player, 13.0, 1)).thenIdle(JUDGED).thenExecute(() -> h.assertTrue(
                his(c, Items.WOODEN_PICKAXE) == 1 && lying(h, c, Items.WOODEN_PICKAXE) == 0, "Thrown late: " + state(h, c, Items.WOODEN_PICKAXE))).thenSucceed();
    }

    /** A giver a few steps off on flat ground: he walks up and the tool lands at them; the following goes on as before. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void heWalksUpToAGiverAFewStepsOff(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        ServerPlayer player = owner(h, c);
        move(h, player, 16.0, 1);
        List<String> said = said(h, c);
        gift(h, c, player, new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(atGiver(h, c, Items.WOODEN_PICKAXE) == 1, "Not brought back: " + state(h, c, Items.WOODEN_PICKAXE)
                        + " at " + h.relativeVec(c.position())))
                .thenExecute(() -> {
                    h.assertTrue(said.size() == 1 && said.getFirst().contains("назад"), "Said: " + said);
                    move(h, player, 26.0, 1);
                })
                .thenWaitUntil(() -> h.assertTrue(c.distanceTo(player) <= 6, "Not following after: " + c.distanceTo(player)))
                .thenSucceed();
    }

    /** The giver walks on while the return waits: he goes after them. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void heGoesAfterAGiverWalkingAway(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        ServerPlayer player = owner(h, c);
        move(h, player, 16.0, 1);
        double[] x = {16};
        gift(h, c, player, new ItemStack(Items.WOODEN_PICKAXE));
        h.onEachTick(() -> {
            if (x[0] < 23 && his(c, Items.WOODEN_PICKAXE) == 1) move(h, player, x[0] += .1, 1);
        });
        h.succeedWhen(() -> h.assertTrue(x[0] >= 23 && atGiver(h, c, Items.WOODEN_PICKAXE) == 1, "Not brought back: " + state(h, c, Items.WOODEN_PICKAXE)
                + " at " + h.relativeVec(c.position())));
    }

    /** «Стоп» on the way: the tool stays with him (the following itself goes on after it, as after any «стоп»). */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aStopOnTheWayKeepsIt(GameTestHelper h) { toldOnTheWay(h, "stop"); }

    /** «Стой» on the way: the walk ends where he is. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aStayOnTheWayEndsTheWalk(GameTestHelper h) { toldOnTheWay(h, "wait"); }

    private static void toldOnTheWay(GameTestHelper h, String order) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        ServerPlayer player = owner(h, c);
        move(h, player, 17.5, 1);
        List<String> said = said(h, c);
        // Measured from where the gift was taken up: a stroll before that is no walk to the giver.
        double[] far = {-1};
        var stopped = new net.minecraft.world.phys.Vec3[1];
        gift(h, c, player, new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenWaitUntil(() -> {
                    if (far[0] < 0 && his(c, Items.WOODEN_PICKAXE) == 1) far[0] = c.distanceTo(player);
                    h.assertTrue(far[0] > 0 && c.distanceTo(player) < far[0] - 1, "Not on the way");
                })
                .thenExecute(() -> CompanionEvents.executeAction(player, order, "", 1))
                .thenIdle(10).thenExecute(() -> stopped[0] = c.position())
                .thenIdle(JUDGED).thenExecute(() -> {
                    keptQuietly(h, c, said);
                    if (order.equals("wait")) h.assertTrue(c.position().distanceTo(stopped[0]) < .3 && c.distanceTo(player) > 3.2, "Walked on: " + h.relativeVec(c.position()));
                }).thenSucceed();
    }

    /** Told to stay before the gift: he does not leave his place for a giver out of reach. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void toldToStayHeDoesNotLeaveHisPlace(GameTestHelper h) {
        CompanionEntity c = setup(h);
        ServerPlayer player = owner(h, c);
        move(h, player, 16.0, 1);
        h.assertTrue(CompanionEvents.executeAction(player, "wait", "", 1).success(), "Refused: " + c.getLastTaskResult());
        staysPut(h, c, player);
    }

    /** Lava all across, no way round: not a step into it or over it, and the tool stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void behindLavaWithNoWayRoundHeKeepsIt(GameTestHelper h) { keptThisSide(h, Blocks.LAVA); }

    /** Water all across: he does not swim for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void behindWaterHeDoesNotSwimForIt(GameTestHelper h) { keptThisSide(h, Blocks.WATER); }

    private static void keptThisSide(GameTestHelper h, net.minecraft.world.level.block.Block across) {
        CompanionEntity c = setup(h);
        // Under the floor first: water and lava stay where they are put.
        for (int z = 0; z < 32; z++) {
            h.setBlock(new BlockPos(13, -1, z), Blocks.STONE);
            h.setBlock(new BlockPos(13, 0, z), across);
        }
        ServerPlayer player = owner(h, c);
        move(h, player, 16.0, 1);
        float health = c.getHealth();
        // The ten seconds of the return: after them he is on his own again, and the stroll of the following goes where it goes.
        h.onEachTick(() -> {
            if (h.getTick() < 200) h.assertTrue(h.relativeVec(c.position()).x < 13.5 && !c.isInWater() && !c.isInLava() && !c.isOnFire() && c.getHealth() >= health,
                    "Went in: " + h.relativeVec(c.position()));
        });
        twoPickaxes(c);
        List<String> said = said(h, c);
        gift(h, c, player, new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(300).thenExecute(() -> keptQuietly(h, c, said)).thenSucceed();
    }

    private static void staysPut(GameTestHelper h, CompanionEntity c, ServerPlayer player) {
        twoPickaxes(c);
        var spot = c.position();
        List<String> said = said(h, c);
        gift(h, c, player, new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(300).thenExecute(() -> {
            keptQuietly(h, c, said);
            h.assertTrue(c.position().distanceTo(spot) < .5, "Left his place: " + h.relativeVec(c.position()));
        }).thenSucceed();
    }

    private static void keptSilently(GameTestHelper h, CompanionEntity c, ServerPlayer player) {
        twoPickaxes(c);
        c.setFollowing(false);
        List<String> said = said(h, c);
        gift(h, c, player, new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(300).thenExecute(() -> keptQuietly(h, c, said)).thenSucceed();
    }

    /** During an order he only keeps it: no line, no return, and none later when the order is over. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void duringAnOrderItIsOnlyKept(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "gather_dirt", "", 4).success(), "Order refused: " + c.getLastTaskResult());
        List<String> lines = said(h, c);
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, lines))
                .thenExecute(() -> CompanionEvents.executeAction(owner(h, c), "stop", "", 1))
                .thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, lines)).thenSucceed();
    }

    /** A long goal under way: the same, though no order of work runs this very tick. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void duringALongGoalItIsOnlyKept(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "pursue_goal", "gear_up", 1).status() == dev.aicompanion.entity.CompanionActionResult.Status.ACCEPTED, "Goal refused");
        int lines = c.autonomyLineSerial();
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1 && lying(h, c, Items.WOODEN_PICKAXE) == 0,
                "Returned during a goal: " + state(h, c, Items.WOODEN_PICKAXE))).thenSucceed();
    }

    /** A target alone, no monster about: kept without a word. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void withATargetAloneItIsOnlyKept(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        var cow = h.spawn(EntityType.COW, new BlockPos(10, 1, 13));
        cow.setNoAi(true);
        cow.setInvulnerable(true);
        List<String> said = said(h, c);
        h.onEachTick(() -> c.setTarget(cow));
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, said)).thenSucceed();
    }

    /** A monster near, no target of his: the same. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void withAMonsterNearAloneItIsOnlyKept(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        var zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(10, 1, 15));
        zombie.setNoAi(true);
        zombie.setInvulnerable(true);
        List<String> said = said(h, c);
        h.onEachTick(() -> c.setTarget(null));
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, said)).thenSucceed();
    }

    /** The owner below three hearts is trouble: kept without a word. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void withTheOwnerNearDeathItIsOnlyKept(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        owner(h, c).setHealth(5);
        List<String> said = said(h, c);
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, said)).thenSucceed();
    }

    /** Another player's throw is not the owner's gift. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void anotherPlayersThrowIsOnlyKept(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        var other = h.makeMockServerPlayerInLevel();
        move(h, other, 12.0, 1);
        List<String> said = said(h, c);
        gift(h, c, other, new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, said)).thenSucceed();
    }

    /** «Стоп» between the pick-up and the return: he keeps it. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aStopBeforeTheReturnKeepsIt(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        List<String> lines = said(h, c);
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1, "Not picked up"))
                .thenExecute(() -> CompanionEvents.executeAction(owner(h, c), "stop", "", 1))
                .thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, lines)).thenSucceed();
    }

    /** What a mob threw and what only lies there is no gift. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void whatNoPlayerThrewIsNoGift(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        var villager = h.spawn(EntityType.VILLAGER, new BlockPos(3, 1, 3));
        villager.setNoAi(true);
        int lines = c.autonomyLineSerial();
        gift(h, c, villager, new ItemStack(Items.WOODEN_PICKAXE));
        gift(h, c, null, new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 2 && c.autonomyLineSerial() == lines,
                "Taken for a gift: " + state(h, c, Items.WOODEN_PICKAXE))).thenSucceed();
    }

    /** The giver walks off before the return, or dies: nothing is thrown after them, nothing is lost. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void theGiverGoneHeKeepsIt(GameTestHelper h) { giverGone(h, player -> {
        var far = h.absoluteVec(new net.minecraft.world.phys.Vec3(30.5, 1, 30.5));
        player.teleportTo(far.x, far.y, far.z);
    }); }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void theGiverDeadHeKeepsIt(GameTestHelper h) { giverGone(h, player -> player.setHealth(0)); }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void theGiverInAnotherDimensionHeKeepsIt(GameTestHelper h) {
        giverGone(h, player -> player.teleportTo(h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER), 0, 100, 0, 0, 0));
    }

    private static void giverGone(GameTestHelper h, java.util.function.Consumer<ServerPlayer> leave) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        ServerPlayer player = owner(h, c);
        gift(h, c, player, new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1, "Not picked up"))
                .thenExecute(() -> {
                    c.setFollowing(false); // or he simply comes after them and hands it over there
                    leave.accept(player);
                })
                .thenIdle(300).thenExecute(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1 && lying(h, c, Items.WOODEN_PICKAXE) == 0,
                        "Thrown with nobody there: " + state(h, c, Items.WOODEN_PICKAXE))).thenSucceed();
    }

    /** A reload between the pick-up and the return: the pickaxe is in the bag, once. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aReloadBeforeTheReturnKeepsItOnce(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1, "Not picked up"))
                .thenExecute(() -> c.load(c.saveWithoutId(new CompoundTag())))
                .thenIdle(JUDGED).thenExecute(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) + lying(h, c, Items.WOODEN_PICKAXE) == 1,
                        "Lost or doubled: " + state(h, c, Items.WOODEN_PICKAXE))).thenSucceed();
    }

    /** A full bag takes nothing up: the gift lies where it fell, and nothing of his is thrown out for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aFullBagLeavesTheGiftLying(GameTestHelper h) {
        CompanionEntity c = setup(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        int lines = c.autonomyLineSerial();
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> h.assertTrue(lying(h, c, Items.WOODEN_PICKAXE) == 1 && c.autonomyLineSerial() == lines,
                "Full bag: " + state(h, c, Items.WOODEN_PICKAXE))).thenSucceed();
    }

    /** «Это тебе» while the third one waits to go back: he keeps it. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void toldWhileItWaitsHeKeepsIt(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        UUID player = c.getOwnerId();
        h.assertTrue(!CompanionToolGift.open(player), "Open with no gift");
        List<String> said = said(h, c);
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1, "Not picked up"))
                .thenExecute(() -> {
                    h.assertTrue(CompanionToolGift.open(player), "A waiting gift is not open");
                    CompanionToolGift.keep(c);
                    h.assertTrue(!CompanionToolGift.open(player), "Still open after he was told");
                })
                .thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, said)).thenSucceed();
    }

    /** «Оставь себе» after the return: thrown again within the minute, it stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void toldAfterTheReturnHeKeepsTheNextThrow(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> {
            h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 0 && CompanionToolGift.open(c.getOwnerId()), "Not returned or not open: " + state(h, c, Items.WOODEN_PICKAXE));
            h.assertTrue(CompanionToolGift.keep(c).contains("брось ещё раз"), "Wrong answer");
            for (ItemEntity item : h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds().inflate(2))) item.discard();
            gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        }).thenIdle(JUDGED).thenExecute(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1 && lying(h, c, Items.WOODEN_PICKAXE) == 0,
                "Thrown back again: " + state(h, c, Items.WOODEN_PICKAXE))).thenSucceed();
    }

    /** An order after the return, or the switch off: the words are no longer about the gift. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void anOrderOrTheSwitchClosesTheGift(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> {
            h.assertTrue(CompanionToolGift.open(c.getOwnerId()), "Not open after a return");
            h.assertTrue(CompanionEvents.executeAction(owner(h, c), "gather_dirt", "", 4).success(), "Order refused");
            h.assertTrue(!CompanionToolGift.open(c.getOwnerId()), "Open with an order running");
            gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        }).thenIdle(30).thenExecute(() -> {
            h.assertTrue(!CompanionToolGift.open(c.getOwnerId()), "A gift during an order is open");
            CompanionEvents.executeAction(owner(h, c), "stop", "", 1);
            CompanionToolGift.setOn(c, false);
            gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        }).thenIdle(30).thenExecute(() -> h.assertTrue(!CompanionToolGift.open(c.getOwnerId()), "Open with the switch off")).thenSucceed();
    }

    /** Game 30.12: a diamond set lay in his bag while he said «брони нет, держусь подальше». A thrown set goes on with one line for all of it; what he wore goes into the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void thrownArmorGoesOnAtOnce(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        List<String> lines = said(h, c);
        for (Item item : List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.IRON_LEGGINGS, Items.DIAMOND_HORSE_ARMOR)) gift(h, c, owner(h, c), new ItemStack(item));
        // Boots nobody threw are only kept.
        gift(h, c, null, new ItemStack(Items.DIAMOND_BOOTS));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.IRON_LEGGINGS, Items.DIAMOND_HORSE_ARMOR, Items.DIAMOND_BOOTS)
                .stream().noneMatch(item -> lying(h, c, item) > 0), "Still lying")).thenIdle(JUDGED).thenExecute(() -> {
            h.assertTrue(c.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIAMOND_HELMET) && c.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE), "Not put on: " + c.getEquipmentForAi());
            h.assertTrue(c.getItemBySlot(EquipmentSlot.LEGS).is(Items.DIAMOND_LEGGINGS) && c.getItemBySlot(EquipmentSlot.FEET).isEmpty(), "Put on what he should not: " + c.getEquipmentForAi());
            h.assertTrue(his(c, Items.IRON_CHESTPLATE) == 1 && his(c, Items.IRON_LEGGINGS) == 1 && his(c, Items.DIAMOND_CHESTPLATE) == 0, "The bag: " + c.getStoredItemsSummary());
            gift(h, c, owner(h, c), new ItemStack(Items.IRON_BOOTS));
        }).thenWaitUntil(() -> h.assertTrue(c.getItemBySlot(EquipmentSlot.FEET).is(Items.IRON_BOOTS), "The last piece of the set not put on: " + c.getEquipmentForAi())).thenIdle(JUDGED).thenExecute(() ->
                h.assertTrue(lines.stream().filter(line -> line.contains("Уже на мне")).count() == 1, "Said: " + lines)).thenSucceed();
    }

    /** The switch off: as before, everything is simply kept. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void switchedOffHeOnlyKeeps(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        CompanionToolGift.setOn(c, false);
        List<String> lines = said(h, c);
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, lines)).thenSucceed();
    }

    /** «Дай кирку» with two in the bag: the spare goes, the best stays, whichever slot comes first. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void askedForAPickaxeHeGivesTheSpare(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        hand(h, c, "pickaxe", Items.STONE_PICKAXE, Items.IRON_PICKAXE);
    }

    /** Of two alike the worn one is the spare, whichever slot comes first. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void askedForAPickaxeHeGivesTheMoreWornOfTwoAlike(GameTestHelper h) {
        CompanionEntity c = setup(h);
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(200);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, worn);
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "give_items", "pickaxe", 1).success(), "Refused: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && his(c, Items.IRON_PICKAXE) == 1, "Not given: " + c.getLastTaskResult());
            boolean wornStays = c.getMainHandItem().isDamaged();
            for (int slot = 0; slot < c.getContainerSize(); slot++) wornStays |= c.getItem(slot).isDamaged();
            h.assertTrue(!wornStays, "He kept the worn one and gave the whole one");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void askedForASwordHeGivesTheSpare(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        c.setItem(1, new ItemStack(Items.STONE_SWORD));
        hand(h, c, "sword", Items.STONE_SWORD, Items.IRON_SWORD);
    }

    /** Gold digs fastest and gives nothing from the ore: the diamond one stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aGoldPickaxeIsTheSpareBesideADiamondOne(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.GOLDEN_PICKAXE));
        hand(h, c, "pickaxe", Items.GOLDEN_PICKAXE, Items.DIAMOND_PICKAXE);
    }

    /** One he made for himself is no «just made» one for the player: the weaker goes, his new iron one stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void theOneHeMadeForHimselfStays(GameTestHelper h) {
        CompanionEntity c = setup(h);
        craftThenHand(h, c, "auto", Items.STONE_PICKAXE, Items.IRON_PICKAXE);
    }

    /** One made for the player on their order goes, the stronger though it is. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void theOneMadeForThePlayerGoes(GameTestHelper h) {
        CompanionEntity c = setup(h);
        craftThenHand(h, c, dev.aicompanion.client.PlannedAction.FOR_PLAYER, Items.IRON_PICKAXE, Items.STONE_PICKAXE);
    }

    /** An iron pickaxe made by {@code slot}'s order beside an old stone one, then «дай кирку». */
    private static void craftThenHand(GameTestHelper h, CompanionEntity c, String slot, Item gone, Item stays) {
        h.setBlock(new BlockPos(10, 1, 9), Blocks.CRAFTING_TABLE);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(1, new ItemStack(Items.IRON_INGOT, 3));
        c.setItem(2, new ItemStack(Items.STICK, 2));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "craft_item", "minecraft:iron_pickaxe", 1, slot).status()
                != dev.aicompanion.entity.CompanionActionResult.Status.FAILED, "Refused: " + c.getLastTaskResult());
        boolean[] asked = {false};
        h.succeedWhen(() -> {
            if (!asked[0]) {
                h.assertTrue(!c.isWorking() && his(c, Items.IRON_PICKAXE) == 1, "Not made yet: " + c.getLastTaskResult());
                h.assertTrue(CompanionEvents.executeAction(owner(h, c), "give_items", "pickaxe", 1).success(), "Refused: " + c.getLastTaskResult());
                asked[0] = true;
            }
            h.assertTrue(!c.isWorking() && his(c, gone) == 0 && his(c, stays) == 1,
                    "Gave the wrong one: " + c.getStoredItemsSummary() + " hand " + c.getMainHandItem() + " " + c.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aGoldAxeIsTheSpareBesideADiamondOne(GameTestHelper h) { goldAndDiamond(h, "axe", Items.GOLDEN_AXE, Items.DIAMOND_AXE); }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aGoldShovelIsTheSpareBesideADiamondOne(GameTestHelper h) { goldAndDiamond(h, "shovel", Items.GOLDEN_SHOVEL, Items.DIAMOND_SHOVEL); }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aGoldHoeIsTheSpareBesideADiamondOne(GameTestHelper h) { goldAndDiamond(h, "hoe", Items.GOLDEN_HOE, Items.DIAMOND_HOE); }

    private static void goldAndDiamond(GameTestHelper h, String kind, Item gold, Item diamond) {
        CompanionEntity c = setup(h);
        c.setItem(0, new ItemStack(diamond));
        c.setItem(1, new ItemStack(gold));
        hand(h, c, kind, gold, diamond);
    }

    private static void hand(GameTestHelper h, CompanionEntity c, String kind, Item gone, Item stays) {
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "give_items", kind, 1).success(), "Refused: " + c.getLastTaskResult());
        h.succeedWhen(() -> h.assertTrue(!c.isWorking() && his(c, gone) == 0 && his(c, stays) == 1,
                "Gave the wrong one: " + c.getStoredItemsSummary() + " hand " + c.getMainHandItem() + " " + c.getLastTaskResult()));
    }

    /** The words that mean «keep it», and those that do not; with no tool waiting none of them does. */
    @GameTest(template = "empty")
    public static void theWordsForKeepingAndForGiving(GameTestHelper h) {
        var before = CompanionWorkCommands.workContext();
        List<String> keeping = List.of("держи, это тебе", "Олег, это тебе", "на, это тебе!", "это тебе", "это тебе подарок", "оставь себе",
                "оставь её себе", "это подарок", "держи, оставь себе");
        try {
            CompanionWorkCommands.useWorkContext(CompanionWorkCommands.workContext().withGiftOpen(() -> true));
            for (String said : keeping) h.assertTrue("companion keep_gift".equals(route(said)), said);
            for (String said : List.of("держи", "это тебе?", "не оставляй себе", "это не тебе", "оставь себе пару досок", "что тебе оставить себе",
                    "оставь меня", "это тебе не поможет")) h.assertTrue(!"companion keep_gift".equals(route(said)), said);
            CompanionWorkCommands.useWorkContext(CompanionWorkCommands.workContext().withGiftOpen(() -> false));
            for (String said : keeping) h.assertTrue(!"companion keep_gift".equals(route(said)), "With no gift: " + said);
        } finally {
            CompanionWorkCommands.useWorkContext(before);
        }
        h.assertTrue(!CompanionLocalCommands.cancelsPlans("companion keep_gift"), "It drops the plans");
        h.assertTrue("companion work give_items 2 pickaxe".equals(route("дай две кирки")), "дай две кирки");
        for (String said : List.of("не давай кирку", "у тебя есть кирка?")) {
            String command = route(said);
            h.assertTrue(command == null || !command.contains("give_items"), said + " → " + command);
        }
        h.succeed();
    }

    /**
     * «Возвращать лишний инструмент» off: only the promise to return leaves the list of abilities, he still takes a gift. The client's
     * settings are loaded for this one synchronous call, in a batch of its own.
     */
    @GameTest(template = "empty", batch = "gift_settings")
    public static void switchedOffOnlyTheReturnLeavesTheAbilities(GameTestHelper h) {
        boolean loaded = OpenRouterConfig.SPEC.isLoaded();
        if (!loaded) ConfigTracker.acceptSyncedConfig(ModConfigs.getModConfigs(AICompanionMod.MOD_ID).getFirst(), new byte[0]);
        boolean before = OpenRouterConfig.RETURN_SPARE_TOOLS.get();
        try {
            OpenRouterConfig.RETURN_SPARE_TOOLS.set(true);
            Set<String> on = listed();
            OpenRouterConfig.RETURN_SPARE_TOOLS.set(false);
            Set<String> off = listed();
            Set<String> gone = new java.util.HashSet<>(on);
            gone.removeAll(off);
            h.assertTrue(on.containsAll(off) && gone.equals(Set.of("лишний подаренный инструмент бросаю тебе обратно")), "The switch takes out: " + gone);
            h.assertTrue(off.contains("беру подаренный инструмент в дело или в запас"), "Off, the taking of a gift is not named: " + off);
        } finally {
            OpenRouterConfig.RETURN_SPARE_TOOLS.set(before);
            if (!loaded) OpenRouterConfig.SPEC.acceptConfig(null);
        }
        h.succeed();
    }

    /** The phrases «расскажи все умения» names now. */
    private static Set<String> listed() {
        String answer = CompanionAbilities.answer(route("расскажи все умения"));
        return CompanionAbilities.phrases().stream().filter(phrase -> answer.contains(") " + phrase + ";") || answer.endsWith(") " + phrase + "."))
                .collect(Collectors.toSet());
    }

    private static String route(String said) { return CompanionLocalCommands.route(said, "Олег", List.of(), false); }

    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 10, 1, 10);
        var player = h.makeMockServerPlayerInLevel();
        var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(13.0, 1, 10.5));
        player.teleportTo(at.x, at.y, at.z);
        player.setInvulnerable(true);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setLifestyle(false, false);
        return c;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    private static void twoPickaxes(CompanionEntity c) {
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
    }

    /** A thrown stack at his feet, as the game makes it for a player's Q. */
    private static void gift(GameTestHelper h, CompanionEntity c, Entity thrower, ItemStack stack) {
        ItemEntity item = new ItemEntity(h.getLevel(), c.getX(), c.getY() + .3, c.getZ(), stack, 0, 0, 0);
        if (thrower != null) item.setThrower(thrower);
        item.setPickUpDelay(10);
        h.assertTrue(h.getLevel().addFreshEntity(item), "Not thrown");
    }

    /** Every line he says from now on. */
    private static List<String> said(GameTestHelper h, CompanionEntity c) {
        List<String> said = new java.util.ArrayList<>();
        int[] serial = {c.autonomyLineSerial()};
        h.onEachTick(() -> {
            if (c.autonomyLineSerial() != serial[0]) said.add(c.autonomyLine());
            serial[0] = c.autonomyLineSerial();
        });
        return said;
    }

    private static void move(GameTestHelper h, ServerPlayer player, double x, int y) {
        var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(x, y, 10.5));
        player.teleportTo(at.x, at.y, at.z);
    }

    /** In the player's bag, or lying within two blocks and a half of them. */
    private static int atGiver(GameTestHelper h, CompanionEntity c, Item item) {
        ServerPlayer player = owner(h, c);
        return player.getInventory().countItem(item) + h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2.5, 1, 2.5),
                e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static void keptQuietly(GameTestHelper h, CompanionEntity c, List<String> said) {
        h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1 && lying(h, c, Items.WOODEN_PICKAXE) == 0, "Not kept: " + state(h, c, Items.WOODEN_PICKAXE));
        h.assertTrue(said.stream().noneMatch(line -> line.contains("назад") || line.contains("запас") || line.contains("в дело")), "Spoke of it: " + said);
    }

    private static int his(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }

    private static int lying(GameTestHelper h, CompanionEntity c, Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds().inflate(2), e -> e.getItem().is(item)).stream()
                .mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static String state(GameTestHelper h, CompanionEntity c, Item item) {
        return "his " + his(c, item) + ", lying " + lying(h, c, item) + ", line «" + c.autonomyLine() + "», " + c.getStoredItemsSummary();
    }
}
