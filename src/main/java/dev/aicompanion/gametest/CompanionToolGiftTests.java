package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionToolGift;
import java.util.List;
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
            h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 0 && lying(h, c, Items.WOODEN_PICKAXE) == 1, "Not thrown back: " + state(h, c, Items.WOODEN_PICKAXE));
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

    /** During an order he only keeps it: no line, no return, and none later when the order is over. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void duringAnOrderItIsOnlyKept(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "gather_dirt", "", 4).success(), "Order refused: " + c.getLastTaskResult());
        int lines = c.autonomyLineSerial();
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

    /** A fight: kept without a word. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void inAFightItIsOnlyKept(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        var zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(10, 1, 13));
        zombie.setNoAi(true);
        zombie.setInvulnerable(true);
        c.setTarget(zombie);
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> {
            h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1 && lying(h, c, Items.WOODEN_PICKAXE) == 0, "Returned in a fight: " + state(h, c, Items.WOODEN_PICKAXE));
        }).thenSucceed();
    }

    /** «Стоп» between the pick-up and the return: he keeps it. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aStopBeforeTheReturnKeepsIt(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        int lines = c.autonomyLineSerial();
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

    /** «Это тебе»: said before or after the throw, he keeps the third one. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void toldItIsHisHeKeepsIt(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        CompanionToolGift.keep(c);
        int lines = c.autonomyLineSerial();
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, lines)).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void toldAfterThePickupHeKeepsIt(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        int lines = c.autonomyLineSerial();
        gift(h, c, owner(h, c), new ItemStack(Items.WOODEN_PICKAXE));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1, "Not picked up"))
                .thenExecute(() -> CompanionToolGift.keep(c))
                .thenIdle(JUDGED).thenExecute(() -> keptQuietly(h, c, lines)).thenSucceed();
    }

    /** The switch off: as before, everything is simply kept. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void switchedOffHeOnlyKeeps(GameTestHelper h) {
        CompanionEntity c = setup(h);
        twoPickaxes(c);
        CompanionToolGift.setOn(c, false);
        int lines = c.autonomyLineSerial();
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

    private static void hand(GameTestHelper h, CompanionEntity c, String kind, Item gone, Item stays) {
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "give_items", kind, 1).success(), "Refused: " + c.getLastTaskResult());
        h.succeedWhen(() -> h.assertTrue(!c.isWorking() && his(c, gone) == 0 && his(c, stays) == 1,
                "Gave the wrong one: " + c.getStoredItemsSummary() + " hand " + c.getMainHandItem() + " " + c.getLastTaskResult()));
    }

    /** The words that mean «keep it», and those that do not. */
    @GameTest(template = "empty")
    public static void theWordsForKeepingAndForGiving(GameTestHelper h) {
        for (String said : List.of("держи, это тебе", "Олег, это тебе", "на, это тебе!", "это тебе", "оставь себе", "оставь её себе", "это подарок", "держи, оставь себе"))
            h.assertTrue("companion keep_gift".equals(CompanionLocalCommands.route(said, "Олег", List.of(), false)), said);
        for (String said : List.of("держи", "это тебе?", "не оставляй себе", "это не тебе", "оставь себе пару досок", "что тебе оставить себе", "оставь меня", "это тебе не поможет"))
            h.assertTrue(!"companion keep_gift".equals(CompanionLocalCommands.route(said, "Олег", List.of(), false)), said);
        h.assertTrue(!CompanionLocalCommands.cancelsPlans("companion keep_gift"), "It drops the plans");
        h.assertTrue("companion work give_items 2 pickaxe".equals(CompanionLocalCommands.route("дай две кирки", "Олег", List.of(), false)), "дай две кирки");
        for (String said : List.of("не давай кирку", "у тебя есть кирка?")) {
            String command = CompanionLocalCommands.route(said, "Олег", List.of(), false);
            h.assertTrue(command == null || !command.contains("give_items"), said + " → " + command);
        }
        h.succeed();
    }

    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 10, 1, 10);
        var player = h.makeMockServerPlayerInLevel();
        var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(14.5, 1, 10.5));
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

    private static void keptQuietly(GameTestHelper h, CompanionEntity c, int lines) {
        h.assertTrue(his(c, Items.WOODEN_PICKAXE) == 1 && lying(h, c, Items.WOODEN_PICKAXE) == 0, "Not kept: " + state(h, c, Items.WOODEN_PICKAXE));
        h.assertTrue(c.autonomyLineSerial() == lines || !c.autonomyLine().contains("назад") && !c.autonomyLine().contains("запас"), "Spoke: " + c.autonomyLine());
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
