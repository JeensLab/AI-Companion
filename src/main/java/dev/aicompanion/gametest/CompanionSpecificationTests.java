package dev.aicompanion.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.*;
import dev.aicompanion.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import java.util.List;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSpecificationTests {
    @GameTest(template = "empty")
    public static void aListInsteadOfAPlanFieldRejectsTheWholeAnswer(GameTestHelper h) {
        for (String bad : List.of("""
                {"action":["give_items"],"item":"all"}""", """
                {"action":"give_items","item":["all"]}""", """
                {"action":"give_items","item":"minecraft:diamond","count":[2]}""", """
                {"action":"wait","seconds":[7]}""")) {
            var message = new JsonObject();
            message.addProperty("content", "{\"steps\":[{\"action\":\"come\"}," + bad + "]}");
            assertMalformedAnswer(h, message);
        }
        var route = new JsonObject();
        route.addProperty("content", """
                {"steps":[{"action":"go_to_place","item":"дом"}],"repeat":[2]}""");
        assertMalformedAnswer(h, route);
        assertMalformedAnswer(h, JsonParser.parseString("""
                {"tool_calls":[{"function":{"name":["queue_companion_plan"],"arguments":{"steps":[{"action":"come"}]}}}]}""").getAsJsonObject());
        var good = CompanionPlanCodec.parsePlan(JsonParser.parseString("""
                [{"action":"give_items","item":"minecraft:diamond","count":2,"slot":null}]"""));
        h.assertTrue(good.size() == 1 && good.getFirst().count() == 2, "Valid stack refused");
        h.succeed();
    }

    private static void assertMalformedAnswer(GameTestHelper h, JsonObject message) {
        try { CompanionPlanCodec.decode(message); }
        catch (IllegalStateException expected) {
            h.assertTrue(CompanionPlanCodec.rejected(expected), "Unexpected refusal: " + expected.getMessage());
            return;
        }
        h.fail("Malformed answer reached the queue: " + message);
    }

    @GameTest(template = "empty")
    public static void aPlacementCannotBeAddedToAStandaloneOrder(GameTestHelper h) {
        for (String step : List.of(
                "{\"action\":\"guide_death\",\"count\":1}",
                "{\"action\":\"row_boat\",\"item\":\"ride:passenger\"}")) {
            var message = new JsonObject();
            message.addProperty("content", "{\"steps\":[" + step + "]}");
            var decoded = CompanionPlanCodec.decode(message);
            h.assertTrue(decoded.actions().size() == 1, "Expected one valid model step: " + step);
            String request = decoded.actions().getFirst().type().equals("row_boat") ? "поставь сундук и садись в лодку" : "поставь сундук и отведи меня к месту смерти";
            assertRejected(h, request, decoded);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theFinalPlanCannotContinueAfterEnteringAPortal(GameTestHelper h) {
        // Supply the prepared steps directly to exercise the final check independently of JSON parsing.
        var plan = new CompanionReply("", List.of(new PlannedAction("enter_portal", 0, 1), new PlannedAction("wait", 5, 1)));
        assertRejected(h, "зайди в портал и подожди", plan);
        h.succeed();
    }

    private static void assertRejected(GameTestHelper h, String request, CompanionReply decoded) {
        CompanionReply result;
        try {
            result = CompanionPlanRequirements.apply(request, decoded);
        } catch (IllegalStateException expected) {
            h.assertTrue(CompanionPlanCodec.rejected(expected), "Unexpected refusal: " + expected.getMessage());
            return;
        }
        h.fail("Expected the whole plan to be rejected: " + result.actions());
    }

    @GameTest(template = "empty")
    public static void preservesAllExplicitBaseRequests(GameTestHelper h) {
        var reply = CompanionPlanRequirements.apply("Можешь внутри нашего дома поставить сундук, печку и сложить все свои вещи в сундук?",
                new CompanionReply("ладно", List.of(new PlannedAction("place_block", 0, 1, "minecraft:chest"))));
        h.assertTrue(reply.actions().size() == 3, "Lost furnace or storage conjunct");
        h.assertTrue(reply.actions().stream().allMatch(s -> s.location().equals("inside_house")), "Lost interior constraint");
        h.assertTrue(reply.actions().get(1).item().equals("minecraft:furnace") && reply.actions().get(2).item().equals("all"), "Wrong prerequisites/storage order");
        h.succeed();
    }
    /** «Остальные вещи оставь себе» put everything away, «все ресурсы» his tools and food too: the wording replaced the model's own step. */
    @GameTest(template = "empty")
    public static void whatTheModelNamedToStoreIsKept(GameTestHelper h) {
        var chest = new PlannedAction("place_block", 0, 1, "minecraft:chest");
        String[][] cases = {{"Поставь сундук, сложи туда камень, остальные вещи оставь себе", "stone", "stone"},
                {"Поставь сундук и сложи в него все ресурсы", "resources", "resources"},
                {"Поставь сундук и сложи в него все вещи кроме еды", "resources", "resources"},
                // Nothing named in the step, or no step at all: the wording says what goes in.
                {"Поставь сундук и сложи в него все свои вещи", "", "all"}, {"Поставь сундук и сложи в него все свои вещи", null, "all"},
                {"Поставь сундук и сложи в него все ресурсы", null, "resources"}, {"Поставь сундук и сложи в него все вещи кроме еды", null, "resources"}};
        for (String[] said : cases) {
            var model = said[1] == null ? List.of(chest) : List.of(chest, new PlannedAction("store_items", 0, 1, said[1]));
            var plan = CompanionPlanRequirements.apply(said[0], new CompanionReply("ладно", model)).actions();
            h.assertTrue(plan.size() == 2 && plan.get(1).type().equals("store_items") && plan.get(1).item().equals(said[2]), "«" + said[0] + "» stores " + said[2] + ": " + plan);
        }
        h.succeed();
    }
    @GameTest(template = "empty")
    public static void questionsAndNegationsDoNotInventActions(GameTestHelper h) {
        var empty = new CompanionReply("хорошо", List.of());
        for (String phrase : List.of("Не надо поставить сундук внутри дома", "Почему ты хочешь поставить сундук?", "Где поставить печку"))
            h.assertTrue(CompanionPlanRequirements.apply(phrase, empty).actions().isEmpty(), "Invented order: " + phrase);
        h.succeed();
    }
    @GameTest(template = "empty")
    public static void aSpecialBlockDoesNotAlsoOrderItsPlainCounterpart(GameTestHelper h) {
        for (String[] pair : List.of(new String[]{"плавильную печь", "blast_furnace"}, new String[]{"сундук-ловушку", "trapped_chest"},
                new String[]{"эндер-сундук", "ender_chest"}, new String[]{"сундук Края", "ender_chest"},
                new String[]{"доменную печь", "blast_furnace"})) {
            var step = new PlannedAction("place_block", 0, 1, "minecraft:" + pair[1]);
            String order = "Поставь " + pair[0];
            var plan = CompanionPlanRequirements.apply(order, new CompanionReply("", List.of(step)));
            h.assertTrue(plan.actions().equals(List.of(step)), "Extra placement: " + plan.actions());
            var empty = CompanionPlanRequirements.apply(order, new CompanionReply("Не могу.", List.of()));
            h.assertTrue(empty.actions().isEmpty(), "Wrong fallback: " + empty.actions());
        }
        var food = CompanionPlanRequirements.apply("Поставь печенье на стол", new CompanionReply("", List.of()));
        h.assertTrue(food.actions().isEmpty(), "Mistook a cookie for a furnace");
        var both = CompanionPlanRequirements.apply("Поставь плавильную печь и обычную печку",
                new CompanionReply("", List.of(new PlannedAction("place_block", 0, 1, "minecraft:blast_furnace"))));
        h.assertTrue(both.actions().size() == 2 && both.actions().getLast().item().equals("minecraft:furnace"), "Lost the plain furnace");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void destinationReferencesAreNotExtraPlacementOrders(GameTestHelper h) {
        var empty = new CompanionReply("хорошо", List.of());
        var near = CompanionPlanRequirements.apply("Поставь сундук рядом с верстаком", empty);
        h.assertTrue(near.actions().size()==1 && near.actions().getFirst().item().equals("minecraft:chest"), "Destination became another order");
        h.assertTrue(CompanionPlanRequirements.apply("Как поставить печку?", empty).actions().isEmpty(), "Question became action");
        h.assertTrue(CompanionPlanRequirements.apply("Поставь сундук или печку", empty).actions().isEmpty(), "Alternative became two actions");
        h.succeed();
    }
    @GameTest(template = "empty")
    public static void nearbyFurnitureIsNotASecondPlacement(GameTestHelper h) {
        var empty = new CompanionReply("", List.of());
        for (String phrase : List.of("Поставь печку у сундука", "Поставь печь справа от верстака",
                "Установи печь между сундуком и верстаком", "Размести печь напротив сундука",
                "Поставь у сундука печь", "Поставь у меня дома печку")) {
            var steps = CompanionPlanRequirements.apply(phrase, empty).actions();
            h.assertTrue(steps.size() == 1 && "minecraft:furnace".equals(steps.getFirst().item()), phrase + " -> " + steps);
        }
        var both = CompanionPlanRequirements.apply("Поставь сундук и печку у верстака", empty).actions();
        h.assertValueEqual(both.stream().map(PlannedAction::item).toList(), List.of("minecraft:chest", "minecraft:furnace"), "Two objects");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void locationProtocolRejectsUnknownDestinations(GameTestHelper h) {
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"place_block\",\"item\":\"minecraft:chest\",\"location\":\"inside_house\"}]"));
        h.assertTrue(plan.getFirst().location().equals("inside_house"), "Interior location lost");
        boolean rejected = false;
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"place_block\",\"item\":\"minecraft:chest\",\"location\":\"anywhere\"}]")); }
        catch (IllegalStateException expected) { rejected = true; }
        h.assertTrue(rejected, "Unknown destination accepted"); h.succeed();
    }
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void missingWorkbenchIsCraftedBeforePlacement(GameTestHelper h) {
        var c = setup(h); c.setItem(0, new ItemStack(Items.OAK_LOG, 2));
        h.assertTrue(c.startWork("place_block", "minecraft:crafting_table", 1).success(), "Order rejected");
        h.succeedWhen(() -> { done(h,c); h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(blocks(h, Blocks.CRAFTING_TABLE) == 1, "No real workbench"); });
    }
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void furnaceIsCraftedAndPlacedFromRealStone(GameTestHelper h) {
        var c = setup(h); c.setItem(0, new ItemStack(Items.COBBLESTONE, 8));
        h.setBlock(new BlockPos(17,1,16), Blocks.CRAFTING_TABLE);
        c.startWork("place_block", "minecraft:furnace", 1);
        h.succeedWhen(() -> { done(h,c); h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(blocks(h, Blocks.FURNACE) == 1 && blocks(h, Blocks.CRAFTING_TABLE) == 1, "Furnace missing or bench duplicated"); });
    }
    @GameTest(template = "tall_tree")
    public static void unknownInteriorFailsWithoutOutsideSubstitution(GameTestHelper h) {
        var c = setup(h); c.setItem(0, new ItemStack(Items.CHEST));
        var result = c.startWork("place_block", "minecraft:chest", 1, "inside_house");
        h.assertTrue(!result.success() && result.status() == CompanionActionResult.Status.BLOCKED, "Missing house was not blocked");
        h.assertTrue(blocks(h, Blocks.CHEST) == 0 && c.getItem(0).is(Items.CHEST), "Placed outside or lost item"); h.succeed();
    }
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void chestGoesInsideSavedHouseThroughDoor(GameTestHelper h) {
        var c = setup(h);
        BlockPos base = new BlockPos(20,0,20);
        for (int x=0;x<5;x++) for (int z=0;z<5;z++) {
            h.setBlock(base.offset(x,0,z), Blocks.OAK_PLANKS); h.setBlock(base.offset(x,4,z), Blocks.OAK_SLAB);
            if (x==0 || x==4 || z==0 || z==4) for(int y=1;y<=3;y++) h.setBlock(base.offset(x,y,z), Blocks.OAK_PLANKS);
        }
        h.setBlock(base.offset(2,1,0), Blocks.AIR); h.setBlock(base.offset(2,2,0), Blocks.AIR);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.NORTH);
        h.setBlock(base.offset(2,1,0), door); h.setBlock(base.offset(2,2,0), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        CompoundTag saved = new CompoundTag(); c.addAdditionalSaveData(saved);
        CompoundTag house = new CompoundTag(); house.putLong("Base", h.absolutePos(base).asLong()); house.putString("Wood", "oak");
        house.putString("Dimension", h.getLevel().dimension().location().toString()); saved.put("SmallHouse", house); c.readAdditionalSaveData(saved);
        c.setItem(0, new ItemStack(Items.CHEST)); c.startWork("place_block", "minecraft:chest", 1, "inside_house");
        h.succeedWhen(() -> { done(h,c); h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            int inside=0; for (BlockPos p:BlockPos.betweenClosed(base.offset(1,1,1),base.offset(3,1,3))) if(h.getBlockState(p).is(Blocks.CHEST)) inside++;
            h.assertTrue(inside==1 && blocks(h, Blocks.CHEST)==1, "Chest placed outside"); });
    }
    @GameTest(template = "tall_tree")
    public static void hiddenCreeperIsNotAnObservation(GameTestHelper h) {
        var c = setup(h); c.setNoAi(true);
        var creeper=h.spawn(EntityType.CREEPER,20,1,16); creeper.setNoAi(true);
        for(int y=1;y<=4;y++) for(int z=13;z<=19;z++) h.setBlock(new BlockPos(18,y,z), Blocks.STONE);
        h.assertTrue(!CompanionHostiles.observed(c,creeper,8), "Creeper seen through solid wall");
        for(int y=1;y<=4;y++) for(int z=13;z<=19;z++) h.setBlock(new BlockPos(18,y,z), Blocks.AIR);
        h.assertTrue(CompanionHostiles.observed(c,creeper,8), "Visible creeper not observed"); h.succeed();
    }
    /**
     * The game's class Monster has no slime, phantom or hoglin in it: the model was told «монстры не замечены» beside them. The nearest are told first:
     * the farther zombies stand first in the game's own list (spawned before the others and at lower x and z), so without the sorting they would take all five places.
     */
    @GameTest(template = "tall_tree", batch = "snapshotthreats")
    public static void theSnapshotNamesEveryFoeInSightTheNearestFirst(GameTestHelper h) {
        var c = setup(h); c.setNoAi(true);
        for (int z = 10; z <= 14; z++) h.spawn(EntityType.ZOMBIE, 8, 1, z).setNoAi(true);
        var slime = h.spawn(EntityType.SLIME, 18, 1, 16); slime.setSize(2, true);
        var tiny = h.spawn(EntityType.SLIME, 16, 1, 18); tiny.setSize(1, true);
        var phantom = h.spawn(EntityType.PHANTOM, 16, 4, 20);
        var hoglin = h.spawn(EntityType.HOGLIN, 21, 1, 16);
        for (net.minecraft.world.entity.Mob mob : List.of(slime, tiny, phantom, hoglin)) mob.setNoAi(true);
        var told = SnapshotLines.threats(c);
        h.assertTrue(told.size() == 5 && told.get(0).startsWith(slime.getName().getString() + " (") && told.stream().filter(foe -> foe.startsWith(slime.getName().getString())).count() == 1
                && told.subList(1, 3).stream().anyMatch(foe -> foe.startsWith(phantom.getName().getString()))
                && told.subList(1, 3).stream().anyMatch(foe -> foe.startsWith(hoglin.getName().getString())), "Told of the foes: " + told);
        h.succeed();
    }
    /** The list ended after eight stacks, without a word of it: with a full hotbar he said «железа нет» of what lay in the bag. */
    @GameTest(template = "empty")
    public static void theSnapshotNamesAllThatThePlayerCarries(GameTestHelper h) {
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var bag = player.getInventory();
        var hotbar = List.of(Items.STONE_SWORD, Items.STONE_PICKAXE, Items.STONE_AXE, Items.STONE_SHOVEL, Items.BREAD, Items.TORCH, Items.COBBLESTONE, Items.BUCKET, Items.OAK_LOG);
        for (int slot = 0; slot < hotbar.size(); slot++) bag.items.set(slot, new ItemStack(hotbar.get(slot)));
        bag.items.set(20, new ItemStack(Items.IRON_INGOT, 12)); bag.items.set(21, new ItemStack(Items.IRON_INGOT, 12)); bag.items.set(35, new ItemStack(Items.RED_BED));
        bag.armor.set(3, new ItemStack(Items.IRON_HELMET)); bag.offhand.set(0, new ItemStack(Items.SHIELD));
        String told = SnapshotLines.playerItems(player);
        for (String part : List.of("24 " + shown(Items.IRON_INGOT), "1 " + shown(Items.RED_BED), "1 " + shown(Items.OAK_LOG), "надето на игроке=" + shown(Items.IRON_HELMET), ", во второй руке игрока=1 " + shown(Items.SHIELD)))
            h.assertTrue(told.contains(part), "Not told: " + part + " in " + told);
        bag.clearContent();
        h.assertTrue(SnapshotLines.playerItems(player).equals("инвентарь игрока=пусто, надето на игроке=ничего, во второй руке игрока=пусто"), "An empty bag: " + SnapshotLines.playerItems(player));
        h.succeed();
    }
    private static String shown(net.minecraft.world.item.Item item) { return new ItemStack(item).getHoverName().getString(); }
    private static CompanionEntity setup(GameTestHelper h) {
        for(int x=0;x<32;x++) for(int z=0;z<32;z++) h.setBlock(new BlockPos(x,0,z),Blocks.BEDROCK);
        var c=h.spawn(AICompanionMod.COMPANION.get(),16,1,16);
        var p=h.makeMockServerPlayerInLevel(); p.teleportTo(c.getX()-4,c.getY(),c.getZ()-4);
        c.setOwnerId(p.getUUID()); p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID()); CompanionEvents.getOwnedCompanion(p);
        c.setSearchRadius(16); return c;
    }
    private static void done(GameTestHelper h, CompanionEntity c) { h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "Still working: "+c.getLastTaskResult()); }
    private static int blocks(GameTestHelper h, net.minecraft.world.level.block.Block b) {
        int n=0; for(BlockPos p:BlockPos.betweenClosed(new BlockPos(0,1,0),new BlockPos(31,5,31))) if(h.getBlockState(p).is(b)) n++; return n;
    }
}
