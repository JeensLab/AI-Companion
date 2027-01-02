package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionAbilities;
import dev.aicompanion.client.CompanionBlockOrder;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionOrderSight;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * «Сломай печку и отдай мне» (BRKBK): a standing block is broken as a player breaks it, the block and what it held are picked
 * up, and with «отдай» all of it is tossed to the player. The block is the nearest of its kind to the player, within 16 blocks of
 * him; what cannot be broken (bedrock) or lacks the tool is refused with the world untouched.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBreakBlockTests {
    /** The Russian names the player sees; the server of a test runs en_us. */
    private static final Map<String, String> NAMES = Map.of("furnace", "Печь", "crafting_table", "Верстак", "chest", "Сундук", "barrel", "Бочка");
    private static final Function<Item, String> RU = item -> {
        String name = NAMES.get(BuiltInRegistries.ITEM.getKey(item).getPath());
        return name != null ? name : new ItemStack(item).getHoverName().getString();
    };

    @GameTest(template = "large_search", timeoutTicks = 300)
    public static void aimedBlockStaysSelectedAfterPlayerLooksAway(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        BlockPos start = h.absolutePos(new BlockPos(15, 1, 8));
        companion.teleportTo(start.getX() + .5, start.getY(), start.getZ() + .5);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        BlockPos target = h.absolutePos(new BlockPos(9, 1, 8)), closer = h.absolutePos(new BlockPos(7, 1, 9));
        BlockPos behind = target.east();
        for (BlockPos pos : List.of(target, closer, behind)) h.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        PlannedAction order = aim(player, target);
        h.assertTrue(order != null && BlockPos.of(Long.parseLong(order.slot())).equals(target), "The first aim missed the marked stone");
        PlannedAction other = aim(player, closer);
        h.assertTrue(other != null && BlockPos.of(Long.parseLong(other.slot())).equals(closer), "The player did not look at the other stone");
        var plan = runAimed(h, companion, order);
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(target).isAir(), "The marked stone still stands");
            h.assertTrue(h.getLevel().getBlockState(closer).is(Blocks.STONE), "The closer stone was mined");
            h.assertTrue(h.getLevel().getBlockState(behind).is(Blocks.STONE), "The adjacent stone was mined");
            h.assertTrue(stored(companion, Items.COBBLESTONE) == 1 && onTheGround(h) == 0, "Oleg did not collect exactly one drop");
            h.assertTrue(companion.didLastTaskSucceed(), plan.join().report());
        });
    }

    /** «Мир глазами Олега»: the player sees through his eyes, his own body looks elsewhere. What an order by sight takes is in the picture. */
    @GameTest(template = "large_search", timeoutTicks = 300)
    public static void throughHisEyesAnOrderTakesWhatIsInHisView(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        BlockPos start = h.absolutePos(new BlockPos(15, 1, 8));
        companion.teleportTo(start.getX() + .5, start.getY(), start.getZ() + .5);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        companion.setMarkersEnabled(true);
        BlockPos own = h.absolutePos(new BlockPos(9, 1, 8)), his = h.absolutePos(new BlockPos(18, 1, 8));
        for (BlockPos pos : List.of(own, his)) h.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        player.lookAt(EntityAnchorArgument.Anchor.EYES, own.getCenter());
        companion.lookAt(EntityAnchorArgument.Anchor.EYES, his.getCenter());
        var view = CompanionOrderSight.of(companion);
        var seen = CompanionMarkerBoard.addPointed(player, "у камня", view.slot());
        h.assertTrue(seen.place() != null && seen.place().x() == his.getX() && seen.place().z() == his.getZ(), "The marker is not in his view: " + seen.message());
        var plain = CompanionMarkerBoard.addPointed(player, "у камня", "auto");
        h.assertTrue(plain.place() != null && plain.place().x() == own.getX(), "Without his view the marker is not at the player's aim: " + plain.message());
        var far = CompanionMarkerBoard.addPointed(player, "далеко", new CompanionOrderSight(view.eye().add(100, 0, 0), view.yaw(), view.pitch()).slot());
        h.assertTrue(far.place() == null && !far.message().contains("прицел"), "A view from far off him was taken, or the player is told to aim where he cannot: " + far.message());
        h.assertTrue(!rejected("[{\"action\":\"row_boat\",\"item\":\"ride:landmark\"}]")
                && rejected("[{\"action\":\"row_boat\",\"item\":\"ride:landmark\",\"slot\":\"" + view.slot() + "\"}]"), "A model plan can name a view");
        h.assertTrue(CompanionBlockOrder.aimed(companion, new EntityHitResult(player)) == null, "A creature in the middle was looked through");
        h.assertTrue(CompanionBlockOrder.noTarget("auto").contains("Наведи прицел") && !CompanionBlockOrder.noTarget(view.slot()).contains("прицел"),
                "The mouse does not turn his view, and the player is told to aim: " + CompanionBlockOrder.noTarget(view.slot()));
        PlannedAction order = CompanionBlockOrder.aimed(companion, null);
        h.assertTrue(order != null && BlockPos.of(Long.parseLong(order.slot())).equals(his), "Not the block in his view: " + order);
        var plan = runAimed(h, companion, order);
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(his).isAir() && stored(companion, Items.COBBLESTONE) == 1, plan.join().report());
            h.assertTrue(h.getLevel().getBlockState(own).is(Blocks.STONE), "The block the player's body looks at was mined");
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void changedAimedBlockIsLeftAlone(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        BlockPos target = h.absolutePos(new BlockPos(9, 1, 8)), neighbor = target.east();
        h.getLevel().setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(neighbor, Blocks.STONE.defaultBlockState());
        PlannedAction order = aim(player, target);
        h.assertTrue(order != null, "No target was captured");
        h.getLevel().setBlockAndUpdate(target, Blocks.DIRT.defaultBlockState());
        var plan = runAimed(h, companion, order);
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The refusal was not reported");
            h.assertTrue(plan.join().report().contains("изменился"), plan.join().report());
            h.assertTrue(h.getLevel().getBlockState(target).is(Blocks.DIRT) && h.getLevel().getBlockState(neighbor).is(Blocks.STONE),
                    "A replacement or neighbor was mined");
            h.assertTrue(onTheGround(h) == 0, "Unexpected drops");
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 220)
    public static void aimedOrderMinesTheBlockUnderThePlayer(GameTestHelper h) {
        aimedOrderMinesUnderfoot(h, true);
    }

    @GameTest(template = "large_search", timeoutTicks = 220)
    public static void aimedOrderMinesTheBlockUnderOleg(GameTestHelper h) {
        aimedOrderMinesUnderfoot(h, false);
    }

    private static void aimedOrderMinesUnderfoot(GameTestHelper h, boolean underPlayer) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        BlockPos target = (underPlayer ? player.blockPosition() : companion.blockPosition()).below();
        h.getLevel().setBlockAndUpdate(target.below(), Blocks.BEDROCK.defaultBlockState());
        h.getLevel().setBlockAndUpdate(target, Blocks.DIRT.defaultBlockState());
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target.getCenter().add(0, .49, 0));
        PlannedAction order = CompanionBlockOrder.capture(player, player.pick(CompanionBlockOrder.RANGE, 1, false));
        h.assertTrue(order != null && BlockPos.of(Long.parseLong(order.slot())).equals(target), "The aim missed the block underfoot");
        var plan = runAimed(h, companion, order);
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(target).isAir(), plan.join().report());
            h.assertTrue(h.getLevel().getBlockState(target.below()).is(Blocks.BEDROCK), "The support below was touched");
            h.assertTrue(stored(companion, Items.DIRT) == 1 && onTheGround(h) == 0, "Oleg did not collect the dirt");
            h.assertTrue(companion.didLastTaskSucceed(), plan.join().report());
        });
    }

    @GameTest(template = "large_search")
    public static void aimedOrdersRefuseBedrockAndStoneWithoutATool(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        BlockPos target = h.absolutePos(new BlockPos(9, 1, 8));
        h.getLevel().setBlockAndUpdate(target, Blocks.BEDROCK.defaultBlockState());
        var bedrock = aim(player, target);
        h.assertTrue(bedrock != null && dispatchAimed(player, bedrock).message().contains("неразрушим"), "Bedrock was not refused");
        h.assertTrue(h.getLevel().getBlockState(target).is(Blocks.BEDROCK), "Bedrock was touched");
        h.getLevel().setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        var stone = aim(player, target);
        h.assertTrue(stone != null && dispatchAimed(player, stone).message().contains("инструмент"), "Missing pickaxe was not reported");
        h.assertTrue(h.getLevel().getBlockState(target).is(Blocks.STONE) && onTheGround(h) == 0, "The stone was touched");
        h.succeed();
    }

    @GameTest(template = "large_search")
    public static void aimedOrdersRefuseMissesAndDistantBlocks(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        BlockPos distant = h.absolutePos(new BlockPos(12, 2, 8));
        h.getLevel().setBlockAndUpdate(distant, Blocks.DIRT.defaultBlockState());
        player.lookAt(EntityAnchorArgument.Anchor.EYES, distant.getCenter());
        HitResult longHit = player.pick(12, 1, false);
        h.assertTrue(longHit instanceof BlockHitResult block && longHit.getType() == HitResult.Type.BLOCK
                && block.getBlockPos().equals(distant), "The long ray did not hit the distant block");
        h.assertTrue(CompanionBlockOrder.capture(player, longHit) == null, "Accepted a hit beyond five blocks");
        HitResult shortHit = player.pick(5, 1, false);
        h.assertTrue(shortHit.getType() == HitResult.Type.MISS, "The short ray hit another block");
        h.assertTrue(CompanionBlockOrder.capture(player, shortHit) == null, "Accepted a miss");
        h.succeed();
    }

    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void cancelledAimedOrderLeavesTheBlockStanding(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        BlockPos target = h.absolutePos(new BlockPos(9, 1, 8));
        h.getLevel().setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        PlannedAction order = aim(player, target);
        h.assertTrue(order != null && dispatchAimed(player, order).status() == CompanionActionResult.Status.ACCEPTED,
                "The aimed order did not start");
        CompanionEvents.executeAction(player, "stop", "", 1);
        h.runAfterDelay(40, () -> {
            h.assertTrue(h.getLevel().getBlockState(target).is(Blocks.STONE), "The cancelled order broke the block");
            h.assertTrue(stored(companion, Items.COBBLESTONE) == 0 && onTheGround(h) == 0, "A cancelled order produced a drop");
            h.succeed();
        });
    }

    @GameTest(template = "large_search")
    public static void aimedOrderIsLocalAndDisclosedOnlyWhenEnabled(GameTestHelper h) {
        for (String phrase : List.of("копай этот блок", "Олег, копай вот этот блок", "копай блок вот этот",
                "тут покопай", "а тут покопай", "тут копай", "копай тут", "копай тут олег", "копай тут, Олег!",
                "бро капай вот этот блок", "Сломай этот блок!", "Олег, копай по моей метке.",
                "добывай тут", "тут добывай", "добывай здесь", "здесь копай", "Олег, копай здесь",
                "пробивай ТУТ", "тут пробивай", "пробивай здесь", "здесь пробивай, Олег",
                "копай в этом месте", "в этом месте копай", "копай вот в этом месте",
                "копай куда я показываю", "копай туда, куда я показываю", "копай там, куда я показываю", "Олег, пробивай там, где показываю",
                "куда я показываю, добывай", "копай куда я смотрю", "сломай блок, на который я показываю")) {
            h.assertTrue(CompanionBlockOrder.COMMAND.equals(CompanionLocalCommands.route(phrase, "Олег", RU)), phrase);
        }
        h.assertTrue(CompanionBlockOrder.COMMAND.equals(CompanionLocalCommands.route("тут копай, Пётр", "Пётр", RU)),
                "The player can put a custom companion name last");
        for (String phrase : List.of("Олег, не копай вот этот блок", "А можно сломать этот блок?", "Сломай этот блок?",
                "тут не копай", "тут копай?", "копай тут и потом иди домой", "скажи, как тут копай",
                "здесь", "не добывай здесь", "пробивай здесь?", "копай в этом месте и потом иди за мной",
                "куда я показываю?", "не копай куда я показываю", "копай куда я показываю, потом иди домой")) {
            h.assertTrue(!CompanionBlockOrder.COMMAND.equals(CompanionLocalCommands.route(phrase, "Олег", RU)), phrase);
        }
        h.assertTrue(rejected("""
                [{"action":"break_target","item":"minecraft:stone"}]
                """), "A model plan can issue an aimed order");
        String abilities = "companion abilities 999";
        h.assertTrue(CompanionAbilities.answer(abilities, true, true, true).contains("блок под твоим прицелом"), "The ability is missing");
        h.assertTrue(!CompanionAbilities.answer(abilities, true, true, false).contains("блок под твоим прицелом"), "A disabled ability is advertised");
        h.succeed();
    }

    private static PlannedAction aim(ServerPlayer player, BlockPos target) {
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target.getCenter());
        return CompanionBlockOrder.capture(player, player.pick(CompanionBlockOrder.RANGE, 1, false));
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> runAimed(GameTestHelper h, CompanionEntity companion, PlannedAction order) {
        return CompanionPlanRunner.run(List.of(order),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-break-target", () -> false));
    }

    private static CompanionActionResult dispatchAimed(ServerPlayer player, PlannedAction order) {
        return CompanionEvents.executeAction(player, order.type(), order.item(), order.count(), order.slot(), "gametest-break-target", order.location());
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void aStandingFurnaceIsBrokenAndGivenNotTheBench(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        BlockPos furnace = h.absolutePos(new BlockPos(12, 1, 8)), bench = h.absolutePos(new BlockPos(12, 1, 11));
        h.getLevel().setBlockAndUpdate(furnace, Blocks.FURNACE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(bench, Blocks.CRAFTING_TABLE.defaultBlockState());
        var plan = say(h, companion, "Олег, сломай печку и отдай мне", "break-furnace");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(furnace).isAir(), "The furnace still stands");
            h.assertTrue(h.getLevel().getBlockState(bench).is(Blocks.CRAFTING_TABLE), "The bench was broken instead");
            h.assertTrue(atPlayer(h, player, Items.FURNACE) == 1, "The furnace did not come to the player: " + atPlayer(h, player, Items.FURNACE) + ", " + plan.join().report());
            h.assertTrue(stored(companion, Items.FURNACE) == 0, "He kept the furnace");
            h.assertTrue(companion.didLastTaskSucceed(), "No success: " + companion.getLastTaskResult());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void theStandingBenchIsBrokenEvenWhenAChestHoldsOne(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        BlockPos bench = h.absolutePos(new BlockPos(12, 1, 8)), chest = h.absolutePos(new BlockPos(12, 1, 11));
        h.getLevel().setBlockAndUpdate(bench, Blocks.CRAFTING_TABLE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        ((net.minecraft.world.Container) h.getLevel().getBlockEntity(chest)).setItem(0, new ItemStack(Items.CRAFTING_TABLE));
        var plan = say(h, companion, "сломай верстак и отдай мне", "break-bench");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(bench).isAir(), "The standing bench still stands");
            h.assertTrue(h.getLevel().getBlockState(chest).is(Blocks.CHEST), "The chest was touched");
            h.assertTrue(((net.minecraft.world.Container) h.getLevel().getBlockEntity(chest)).getItem(0).is(Items.CRAFTING_TABLE), "The chest lost its bench");
            h.assertTrue(atPlayer(h, player, Items.CRAFTING_TABLE) == 1, "Not the one bench to the player: " + atPlayer(h, player, Items.CRAFTING_TABLE));
            h.assertTrue(companion.didLastTaskSucceed(), "No success: " + companion.getLastTaskResult());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void aChestWithThingsComesWholeToHim(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        BlockPos chest = h.absolutePos(new BlockPos(12, 1, 8));
        h.getLevel().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        var inside = (net.minecraft.world.Container) h.getLevel().getBlockEntity(chest);
        inside.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        inside.setItem(1, new ItemStack(Items.STICK, 3));
        var plan = say(h, companion, "сломай сундук", "break-chest");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(chest).isAir(), "The chest still stands");
            h.assertTrue(stored(companion, Items.CHEST) == 1 && stored(companion, Items.COBBLESTONE) == 5 && stored(companion, Items.STICK) == 3,
                    "The bag: chest " + stored(companion, Items.CHEST) + ", stone " + stored(companion, Items.COBBLESTONE) + ", sticks " + stored(companion, Items.STICK));
            h.assertTrue(onTheGround(h) == 0, "Things lie on the ground: " + onTheGround(h));
            h.assertTrue(companion.didLastTaskSucceed(), "No success: " + companion.getLastTaskResult());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void aChestIsGivenWithEverythingInIt(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        BlockPos chest = h.absolutePos(new BlockPos(12, 1, 8));
        h.getLevel().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        var inside = (net.minecraft.world.Container) h.getLevel().getBlockEntity(chest);
        inside.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        inside.setItem(1, new ItemStack(Items.STICK, 3));
        var plan = say(h, companion, "разбей сундук и дай мне", "break-chest-give");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(chest).isAir(), "The chest still stands");
            h.assertTrue(atPlayer(h, player, Items.CHEST) == 1 && atPlayer(h, player, Items.COBBLESTONE) == 5 && atPlayer(h, player, Items.STICK) == 3,
                    "At the player: chest " + atPlayer(h, player, Items.CHEST) + ", stone " + atPlayer(h, player, Items.COBBLESTONE)
                            + ", sticks " + atPlayer(h, player, Items.STICK) + "; " + plan.join().report());
            h.assertTrue(stored(companion, Items.CHEST) + stored(companion, Items.COBBLESTONE) + stored(companion, Items.STICK) == 0, "He kept some of it");
            h.assertTrue(companion.didLastTaskSucceed(), "No success: " + companion.getLastTaskResult());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void giveHandsOverTheStackOfTheBlockNotHisOwnOfTheSameItem(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        ItemStack mine = new ItemStack(Items.IRON_PICKAXE);
        mine.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("mine"));
        companion.setItem(0, mine);
        BlockPos chest = h.absolutePos(new BlockPos(12, 1, 8));
        h.getLevel().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        ((net.minecraft.world.Container) h.getLevel().getBlockEntity(chest)).setItem(0, new ItemStack(Items.IRON_PICKAXE));
        var plan = say(h, companion, "разбей сундук и дай мне", "break-same-item");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + companion.getLastTaskResult());
            List<ItemStack> given = new java.util.ArrayList<>();
            for (ItemStack stack : player.getInventory().items) if (stack.is(Items.IRON_PICKAXE)) given.add(stack);
            for (ItemEntity drop : h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2), found -> found.getItem().is(Items.IRON_PICKAXE))) given.add(drop.getItem());
            h.assertTrue(given.size() == 1 && !given.getFirst().has(net.minecraft.core.component.DataComponents.CUSTOM_NAME), "Given: " + given + "; " + plan.join().report());
            h.assertTrue(companion.getItem(0).is(Items.IRON_PICKAXE) && companion.getItem(0).has(net.minecraft.core.component.DataComponents.CUSTOM_NAME), "He lost his own pickaxe");
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void aFilledShulkerBoxIsCountedOnce(GameTestHelper h) {
        brokenShulkerComesAsOneThing(h, 1, 0);
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void aFilledShulkerBoxNeedsOneFreeCell(GameTestHelper h) {
        brokenShulkerComesAsOneThing(h, 20, 26);
    }

    private static void brokenShulkerComesAsOneThing(GameTestHelper h, int stacksInside, int cellsTaken) {
        arena(h);
        CompanionEntity companion = spawn(h);
        for (int slot = 0; slot < cellsTaken; slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        BlockPos box = h.absolutePos(new BlockPos(12, 1, 8));
        h.getLevel().setBlockAndUpdate(box, Blocks.SHULKER_BOX.defaultBlockState());
        var inside = (net.minecraft.world.Container) h.getLevel().getBlockEntity(box);
        for (int slot = 0; slot < stacksInside; slot++) inside.setItem(slot, new ItemStack(Items.DIAMOND, slot + 1));
        int diamonds = stacksInside * (stacksInside + 1) / 2;
        var plan = CompanionPlanRunner.run(CompanionLocalCommands.actions("companion work break_block 1 minecraft:shulker_box"),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-break-shulker-" + stacksInside, () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + companion.getLastTaskResult());
            int held = 0;
            for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(Items.SHULKER_BOX))
                for (ItemStack stack : companion.getItem(slot).getOrDefault(net.minecraft.core.component.DataComponents.CONTAINER,
                        net.minecraft.world.item.component.ItemContainerContents.EMPTY).nonEmptyItems()) held += stack.getCount();
            h.assertTrue(companion.didLastTaskSucceed() && held == diamonds, "Diamonds in the box he holds: " + held + "; " + companion.getLastTaskResult());
            h.assertTrue(!companion.getLastTaskResult().contains("забрал кто-то другой"), "False report: " + companion.getLastTaskResult());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void aBlockThatDropsNothingIsRefusedAndStands(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        BlockPos glass = h.absolutePos(new BlockPos(10, 1, 8));
        h.getLevel().setBlockAndUpdate(glass, Blocks.GLASS.defaultBlockState());
        CompanionActionResult result = CompanionEvents.executeAction(player(h, companion), "break_block", "minecraft:glass", 1);
        h.assertTrue(!result.success() && result.message().contains("ничего не даёт"), "Glass: " + result.status() + " " + result.message());
        h.assertTrue(h.getLevel().getBlockState(glass).is(Blocks.GLASS) && !companion.isWorking(), "The glass was touched");
        h.succeed();
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void whatSomeoneElseTookFirstIsSaidAndTheRestIsGiven(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        BlockPos chest = h.absolutePos(new BlockPos(12, 1, 8));
        h.getLevel().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        var inside = (net.minecraft.world.Container) h.getLevel().getBlockEntity(chest);
        inside.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        inside.setItem(1, new ItemStack(Items.STICK, 3));
        // Someone beside the chest takes the stone the very moment it spills: the stone never joins the world (no race with his pickup).
        Thief.area = h.getBounds().inflate(2); Thief.taken = Items.COBBLESTONE;
        var plan = say(h, companion, "разбей сундук и отдай мне", "break-taken");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + companion.getLastTaskResult());
            h.assertTrue(atPlayer(h, player, Items.CHEST) == 1 && atPlayer(h, player, Items.STICK) == 3, "Not given what he got: " + plan.join().report());
            h.assertTrue(plan.join().report().contains("кто-то другой") && !plan.join().report().contains("подобрал только"), "Not said honestly: " + plan.join().report());
            Thief.taken = null;
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void theBlockUnderThePlayerIsNeverTheOneBroken(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        BlockPos under = h.absolutePos(new BlockPos(5, 0, 8)), far = h.absolutePos(new BlockPos(12, 1, 8));
        h.getLevel().setBlockAndUpdate(under, Blocks.FURNACE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(far, Blocks.FURNACE.defaultBlockState());
        var plan = say(h, companion, "сломай печку", "break-under");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(under).is(Blocks.FURNACE), "The block under the player was broken");
            h.assertTrue(h.getLevel().getBlockState(far).isAir(), "The other furnace still stands");
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void aBedIsBrokenFromItsFootToo(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        // The foot (x 12) is the half nearest the player; only the head (x 13) carries the bed's loot.
        BlockPos foot = h.absolutePos(new BlockPos(12, 1, 8)), head = h.absolutePos(new BlockPos(13, 1, 8));
        var bed = Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, net.minecraft.core.Direction.EAST);
        h.getLevel().setBlock(head, bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 2);
        h.getLevel().setBlock(foot, bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT), 2);
        var started = CompanionEvents.executeAction(player(h, companion), "break_block", "minecraft:red_bed", 1);
        h.assertTrue(started.success(), "Refused: " + started.message());
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking() && companion.didLastTaskSucceed(), "Not done: " + companion.getLastTaskResult());
            h.assertTrue(!h.getLevel().getBlockState(foot).is(Blocks.RED_BED) && !h.getLevel().getBlockState(head).is(Blocks.RED_BED), "The bed still stands");
            h.assertTrue(stored(companion, Items.RED_BED) == 1, "The bed is not in his bag: " + stored(companion, Items.RED_BED));
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void theChestThePlayerStandsOnIsNeverBroken(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        ServerPlayer player = player(h, companion);
        BlockPos under = h.absolutePos(new BlockPos(5, 1, 8)), far = h.absolutePos(new BlockPos(12, 1, 8));
        h.getLevel().setBlockAndUpdate(under, Blocks.CHEST.defaultBlockState());
        h.getLevel().setBlockAndUpdate(far, Blocks.CHEST.defaultBlockState());
        // A chest is lower than a block: he stands in its cell, not above it.
        player.teleportTo(under.getX() + .5, under.getY() + .875, under.getZ() + .5);
        var plan = say(h, companion, "сломай сундук", "break-stood-on");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(under).is(Blocks.CHEST), "The chest under the player was broken");
            h.assertTrue(h.getLevel().getBlockState(far).isAir(), "The other chest still stands");
        });
    }

    @GameTest(template = "tall_tree", batch = "multitask_break_parked", timeoutTicks = 3600)
    public static void aFurnaceHoldingHisParkedSmeltIsNotTheOneBroken(GameTestHelper h) {
        CompanionEntity companion = CompanionMultitaskSupport.setup(h);
        // The parked smelt's furnace is the one nearer the player; the other one is farther.
        BlockPos parked = new BlockPos(19, 1, 16), other = new BlockPos(10, 1, 24);
        h.setBlock(parked, Blocks.FURNACE);
        h.setBlock(other, Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2)); companion.setItem(2, new ItemStack(Items.STONE_PICKAXE));
        var link = CompanionMultitaskSupport.link(h, companion);
        link.submit(List.of(new dev.aicompanion.client.PlannedAction("smelt_items", 0, 4, "minecraft:beef")), "gametest-break-parked", () -> false);
        boolean[] started = {false};
        h.succeedWhen(() -> {
            if (!started[0]) {
                h.assertTrue(CompanionMultitaskSupport.status(link, "smelt_items") == dev.aicompanion.client.CompanionTaskQueue.Status.WAITING, "Not parked yet: " + companion.getLastTaskResult());
                h.assertTrue(!companion.batches().summaries().isEmpty(), "No batch");
                var result = CompanionEvents.executeAction(CompanionMultitaskSupport.owner(h, companion), "break_block", "minecraft:furnace", 1);
                h.assertTrue(result.success(), "Refused: " + result.message());
                started[0] = true;
            }
            h.assertTrue(!companion.isWorking(), "Still breaking: " + companion.workPhase());
            h.assertTrue(h.getBlockState(parked).is(Blocks.FURNACE), "The furnace of the parked smelt was broken");
            h.assertTrue(h.getBlockState(other).isAir(), "The other furnace still stands: " + companion.getLastTaskResult());
            link.close();
        });
    }

    /** «Сломай этот блок» does not stand in line behind iron or meat that cooks for minutes more. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void theAimedBlockIsBrokenWhileHisSmeltCooks(GameTestHelper h) {
        CompanionEntity companion = CompanionMultitaskSupport.setup(h);
        BlockPos dirt = new BlockPos(13, 1, 11);
        h.setBlock(new BlockPos(19, 1, 16), Blocks.FURNACE);
        h.setBlock(dirt, Blocks.DIRT);
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        var link = new dev.aicompanion.client.CompanionParkLink();
        link.bind(h.getLevel().getServer(), companion.getOwnerId());
        link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef")), "gametest-break-aimed-smelt", () -> false);
        boolean[] asked = {false};
        h.succeedWhen(() -> {
            h.assertTrue(CompanionMultitaskSupport.status(link, "smelt_items") == dev.aicompanion.client.CompanionTaskQueue.Status.WAITING,
                    "The smelt is not at its furnace: " + companion.getLastTaskResult());
            if (!asked[0]) {
                link.submit(List.of(new PlannedAction(CompanionBlockOrder.ACTION, 0, 1, "minecraft:dirt", Long.toString(h.absolutePos(dirt).asLong()),
                        h.getLevel().dimension().location().toString())), "gametest-break-aimed", () -> false);
                asked[0] = true;
            }
            h.assertTrue(h.getBlockState(dirt).isAir(), "The aimed block waits for the furnace: " + CompanionMultitaskSupport.status(link, CompanionBlockOrder.ACTION));
            link.close();
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900)
    public static void theFurnaceNearestToThePlayerIsTheOneBroken(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        // Near him (he stands at 8,8, the player at 5,8) and far from the player, then near the player and far from him.
        BlockPos nearHim = h.absolutePos(new BlockPos(9, 1, 11)), nearPlayer = h.absolutePos(new BlockPos(3, 1, 8));
        h.getLevel().setBlockAndUpdate(nearHim, Blocks.FURNACE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(nearPlayer, Blocks.FURNACE.defaultBlockState());
        var plan = say(h, companion, "сломай печку", "break-nearest");
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The plan is still running: " + companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(nearPlayer).isAir(), "The furnace nearest the player still stands");
            h.assertTrue(h.getLevel().getBlockState(nearHim).is(Blocks.FURNACE), "The other furnace was broken");
            h.assertTrue(stored(companion, Items.FURNACE) == 1, "The furnace is not in his bag: " + stored(companion, Items.FURNACE));
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void bedrockAndNoToolAreRefusedWithTheWorldUntouched(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        BlockPos rock = h.absolutePos(new BlockPos(10, 1, 8)), furnace = h.absolutePos(new BlockPos(10, 1, 10));
        h.getLevel().setBlockAndUpdate(rock, Blocks.BEDROCK.defaultBlockState());
        h.getLevel().setBlockAndUpdate(furnace, Blocks.FURNACE.defaultBlockState());
        ServerPlayer player = player(h, companion);
        CompanionActionResult bedrock = CompanionEvents.executeAction(player, "break_block", "minecraft:bedrock", 1);
        h.assertTrue(!bedrock.success() && bedrock.message().contains("не сломать"), "Bedrock: " + bedrock.status() + " " + bedrock.message());
        // No pickaxe in the bag: a furnace gives nothing to a bare hand, so it is not broken.
        CompanionActionResult bare = CompanionEvents.executeAction(player, "break_block", "minecraft:furnace", 1);
        h.assertTrue(!bare.success() && bare.message().contains("инструмент"), "No tool: " + bare.status() + " " + bare.message());
        h.assertTrue(h.getLevel().getBlockState(rock).is(Blocks.BEDROCK) && h.getLevel().getBlockState(furnace).is(Blocks.FURNACE), "The world changed");
        h.assertTrue(!companion.isWorking(), "A work was left running: " + companion.workPhase());
        h.succeed();
    }

    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void nothingWithinSixteenOfThePlayerIsAnHonestRefusal(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        ServerPlayer player = player(h, companion);
        CompanionActionResult none = CompanionEvents.executeAction(player, "break_block", "minecraft:furnace", 1);
        h.assertTrue(!none.success() && none.message().contains("нет"), "No furnace at all: " + none.status() + " " + none.message());
        // 17 blocks from the player (5,8): out of his 16, though a step from the companion who is sent to it.
        BlockPos far = h.absolutePos(new BlockPos(22, 1, 8));
        h.getLevel().setBlockAndUpdate(far, Blocks.FURNACE.defaultBlockState());
        companion.teleportTo(far.getX() - 1.5, far.getY(), far.getZ() + .5);
        CompanionActionResult tooFar = CompanionEvents.executeAction(player, "break_block", "minecraft:furnace", 1);
        h.assertTrue(!tooFar.success() && h.getLevel().getBlockState(far).is(Blocks.FURNACE), "A furnace 17 blocks off: " + tooFar.status() + " " + tooFar.message());
        h.succeed();
    }

    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void stopLeavesTheBlockStanding(GameTestHelper h) {
        arena(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        BlockPos furnace = h.absolutePos(new BlockPos(14, 1, 8));
        h.getLevel().setBlockAndUpdate(furnace, Blocks.FURNACE.defaultBlockState());
        ServerPlayer player = player(h, companion);
        CompanionActionResult started = CompanionEvents.executeAction(player, "break_block", "minecraft:furnace", 1);
        h.assertTrue(started.success() && companion.isWorking(), "Not started: " + started.status() + " " + started.message());
        h.startSequence().thenIdle(10).thenExecute(() -> CompanionEvents.executeAction(player, "stop", "", 1))
                .thenIdle(5).thenExecute(() -> {
                    h.assertTrue(!companion.isWorking(), "Still working after the stop: " + companion.workPhase());
                    h.assertTrue(h.getLevel().getBlockState(furnace).is(Blocks.FURNACE), "The furnace was broken after the stop");
                }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void theCodecRejectsAnUnknownOrEmptyBlock(GameTestHelper h) {
        for (String bad : List.of("{\"action\":\"break_block\",\"item\":\"minecraft:no_such_block\"}", "{\"action\":\"break_block\",\"item\":\"\"}",
                "{\"action\":\"break_block\"}", "{\"action\":\"break_block\",\"item\":\"minecraft:air\"}",
                "{\"action\":\"break_block\",\"item\":\"minecraft:furnace\",\"count\":3}",
                "{\"action\":\"break_block\",\"item\":\"minecraft:cave_air\"}", "{\"action\":\"break_block\",\"item\":\"minecraft:void_air\"}",
                "{\"action\":\"break_block\",\"item\":\"minecraft:furnace\",\"give\":\"yes\"}", "{\"action\":\"break_block\",\"item\":\"minecraft:furnace\",\"give\":1}"))
            h.assertTrue(rejected("[" + bad + ",{\"action\":\"come\"}]"), "The plan with " + bad + " was not rejected as a whole");
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"break_block\",\"item\":\"minecraft:furnace\",\"give\":true}]"));
        h.assertTrue(plan.size() == 1 && "break_block".equals(plan.getFirst().type()) && "minecraft:furnace".equals(plan.getFirst().item())
                && "give".equals(plan.getFirst().slot()), "The step: " + plan);
        var keep = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"break_block\",\"item\":\"minecraft:furnace\"}]"));
        h.assertTrue("auto".equals(keep.getFirst().slot()), "Without give: " + keep);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theDirectCommandReadsTheBreakAndKeepsTheOldPhrases(GameTestHelper h) {
        String broken = CompanionLocalCommands.route("сломай печку", "Олег", RU);
        h.assertTrue("companion work break_block 1 minecraft:furnace".equals(broken), "сломай печку -> " + broken);
        String given = CompanionLocalCommands.route("Олег, разбей верстак и отдай мне", "Олег", RU);
        h.assertTrue("companion work break_block 1 minecraft:crafting_table give".equals(given), "разбей верстак и отдай мне -> " + given);
        String removed = CompanionLocalCommands.route("разбей бочку и дай мне", "Олег", RU);
        h.assertTrue("companion work break_block 1 minecraft:barrel give".equals(removed), "разбей бочку и дай мне -> " + removed);
        var step = CompanionLocalCommands.actions(given);
        h.assertTrue(step.size() == 1 && "break_block".equals(step.getFirst().type()) && "give".equals(step.getFirst().slot())
                && "minecraft:crafting_table".equals(step.getFirst().item()), "The step of the command: " + step);
        String field = CompanionLocalCommands.route("разбей огород", "Олег", RU);
        h.assertTrue(field != null && field.startsWith("companion work farm_crops "), "разбей огород -> " + field);
        String chests = CompanionLocalCommands.route("убери вещи в сундук", "Олег", RU);
        h.assertTrue(chests != null && !chests.contains("break_block"), "убери вещи в сундук -> " + chests);
        // «Убери» is «put away» (a torch in his hand), and a name many blocks answer to is the model's.
        String put = CompanionLocalCommands.route("убери верстак", "Олег", RU);
        h.assertTrue(put == null || !put.contains("break_block"), "убери верстак -> " + put);
        Function<Item, String> beds = item -> BuiltInRegistries.ITEM.getKey(item).getPath().endsWith("_bed") ? "Кровать " + BuiltInRegistries.ITEM.getKey(item).getPath() : RU.apply(item);
        String bed = CompanionLocalCommands.route("сломай кровать", "Олег", beds);
        h.assertTrue(bed == null || !bed.contains("break_block"), "сломай кровать -> " + bed);
        String fetch = CompanionLocalCommands.route("принеси верстак", "Олег", RU);
        h.assertTrue(fetch == null || !fetch.contains("break_block"), "принеси верстак -> " + fetch);
        h.succeed();
    }

    /** Takes an item as it spills in the area of one test: it is never added to the world. */
    @net.neoforged.fml.common.EventBusSubscriber(modid = AICompanionMod.MOD_ID)
    public static final class Thief {
        static volatile Item taken;
        static volatile net.minecraft.world.phys.AABB area;

        @net.neoforged.bus.api.SubscribeEvent
        public static void join(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
            Item item = taken;
            if (item != null && event.getEntity() instanceof ItemEntity drop && drop.getItem().is(item) && area != null && area.contains(drop.position())) event.setCanceled(true);
        }
    }

    private static boolean rejected(String json) {
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString(json)); return false; }
        catch (IllegalStateException refused) { return true; }
    }

    /** The player's phrase through the router and the runner: a local order, no model. */
    private static CompletableFuture<CompanionPlanRunner.Outcome> say(GameTestHelper h, CompanionEntity companion, String phrase, String trace) {
        String command = CompanionLocalCommands.route(phrase, "Олег", RU);
        h.assertTrue(command != null, "«" + phrase + "» is left to the model");
        return CompanionPlanRunner.run(CompanionLocalCommands.actions(command),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-" + trace, () -> false));
    }

    /** What lies at the player: in his hands' reach on the ground, or already in his inventory. */
    private static int atPlayer(GameTestHelper h, ServerPlayer player, Item item) {
        int total = player.getInventory().countItem(item);
        for (ItemEntity drop : h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2), found -> found.getItem().is(item)))
            total += drop.getItem().getCount();
        return total;
    }

    private static int onTheGround(GameTestHelper h) {
        int total = 0;
        for (ItemEntity drop : h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds().inflate(2))) total += drop.getItem().getCount();
        return total;
    }

    private static int stored(CompanionEntity companion, Item item) {
        int total = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) total += companion.getItem(slot).getCount();
        return total;
    }

    private static ServerPlayer player(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }

    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 24; x++) for (int z = 0; z < 24; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        companion.setFollowing(false);
        return companion;
    }
}
