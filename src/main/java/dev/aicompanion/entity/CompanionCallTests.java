package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** «Олег, тп!» is /companion summon and nothing more; what a summon from far keeps. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCallTests {
    /** The last answer of the command: each scene that reads it does so in the tick it called. */
    private static String said = "";

    @GameTest(template = "empty")
    public static void onlyAPlainCallIsOne(GameTestHelper h) {
        for (String phrase : List.of("Олег, ТП", "тп", "Тп ко мне!", "тпшнись", "тепешнись сюда", "телепортнись", "Олег, телепортируйся ко мне",
                "телепортируйся", "призываю тебя", "иди ко мне, где бы ты ни был", "вернись ко мне где бы ты ни был", "ну тп ко мне пожалуйста", "тп сюда, Олег")) {
            String command = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue("companion call".equals(command), "«" + phrase + "» -> " + command);
        }
        for (String phrase : List.of("тпни меня домой", "тп меня к тебе", "не тп", "не телепортируйся ко мне", "что такое тп?", "у меня есть тп?",
                "тп ко мне?", "тп домой", "тп на базу", "тп ко мне и наруби дров", "тп ко мне через 5 минут", "я сделал тп", "он тпшнулся ко мне",
                "можно тп ко мне", "тп 100 64 100", "ты где? иди сюда", "вернись с того света", "поставь тп", "команда тп ко мне не работает")) {
            String command = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(!"companion call".equals(command), "«" + phrase + "» was taken for a call");
        }
        // The walk to the player stays the walk; «стоп» in front changes nothing of it.
        h.assertTrue("companion summon".equals(CompanionLocalCommands.route("иди ко мне", "Олег")), "The walk changed");
        h.assertTrue(!CompanionLocalCommands.cancelsPlans("companion call"), "A call dropped the plans, the command does not");
        h.succeed();
    }

    /**
     * From some 40 blocks: armour, weapon, bag and what he made for the player stay, the dig he was on is put aside and «продолжай»
     * takes it up once, and there is one of him.
     */
    @GameTest(template = "tall_tree", batch = "call_far", timeoutTicks = 200)
    public static void aSummonFromFarKeepsHisThingsAndPutsTheDigAside(GameTestHelper h) {
        floor(h);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 29, 1, 29);
        var owner = owner(h, c, 3, 3);
        c.setSearchRadius(16);
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        c.forPlayer.order("minecraft:torch", true);
        c.setItem(0, new ItemStack(Items.TORCH, 4));
        c.forPlayer.making(() -> {
            c.forPlayer.crafted("minecraft:torch", List.of(), List.of(new ItemStack(Items.TORCH, 4)));
            return CompanionActionResult.ok("");
        });
        c.forPlayer.orderOver();
        c.setItem(1, new ItemStack(Items.DIAMOND, 5));
        for (int x = 20; x < 24; x++) h.setBlock(new BlockPos(x, 1, 28), Blocks.DIRT);
        var order = CompanionEvents.executeAction(owner, "gather_dirt", "", 3);
        h.assertTrue(c.isWorking(), "No dig to interrupt: " + order.message());
        int owed = c.leftForPlayer("minecraft:torch", -1);
        h.assertTrue(summon(h, owner) == 1, "Summon refused");
        h.assertTrue("Компаньон перенёсся к тебе.".equals(said), "The answer: " + said);
        h.assertTrue(c.distanceToSqr(owner) < 2.5 * 2.5, "Not beside the player: " + c.position());
        h.assertTrue(c.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && c.getItem(1).getCount() == 5, "Things lost");
        h.assertTrue(c.carriedCount("minecraft:iron_sword") == 1 && c.carriedCount("minecraft:torch") == 4
                && owed == 4 && c.leftForPlayer("minecraft:torch", -1) == 4, "What was made for the player: " + c.leftForPlayer("minecraft:torch", -1));
        h.assertTrue(!c.isWorking() && c.parked.hasDig(), "The dig was neither put aside nor ended: working " + c.isWorking());
        var resumed = CompanionEvents.executeAction(owner, "goal_resume", "", 1);
        h.assertTrue(c.isWorking() && !c.parked.hasDig(), "«продолжай» did not take the dig up: " + resumed.message());
        h.assertTrue(one(h, owner) == 1, "Companions: " + one(h, owner));
        h.succeed();
    }

    /**
     * His old place is in an unloaded chunk: a summon is refused and makes no second one. Loaded again, a summon brings him, and the
     * old place loading once more shows no copy and costs him nothing.
     */
    @GameTest(template = "tall_tree", batch = "call_unloaded", timeoutTicks = 2400)
    public static void anUnloadedOlegIsNotDoubledAndTheOldPlaceKeepsNoCopy(GameTestHelper h) {
        floor(h);
        ServerLevel level = h.getLevel();
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var owner = owner(h, c, 12, 12);
        c.setItem(1, new ItemStack(Items.DIAMOND, 5));
        UUID id = c.getUUID();
        BlockPos far = h.absolutePos(new BlockPos(16, 1, 16)).offset(640, 0, 640);
        ChunkPos chunk = new ChunkPos(far);
        level.setChunkForced(chunk.x, chunk.z, true);
        level.getChunk(chunk.x, chunk.z);
        level.setBlockAndUpdate(far.below(), Blocks.BEDROCK.defaultBlockState());
        c.teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        c.setNoGravity(true);
        int[] step = {0};
        long[] since = {0};
        h.succeedWhen(() -> {
            if (step[0] == 0) {
                h.assertTrue(h.getTick() > 20, "Settling");
                level.setChunkForced(chunk.x, chunk.z, false);
                step[0] = 1;
            }
            if (step[0] == 1) {
                h.assertTrue(level.getEntity(id) == null, "His chunk is still loaded");
                h.assertTrue(summon(h, owner) == 0 && one(h, owner) == 0, "An unloaded Oleg was summoned or replaced");
                level.setChunkForced(chunk.x, chunk.z, true);
                step[0] = 2;
            }
            if (step[0] == 2) {
                h.assertTrue(level.getEntity(id) instanceof CompanionEntity, "He has not loaded again");
                h.assertTrue(summon(h, owner) == 1, "Summon refused");
                level.setChunkForced(chunk.x, chunk.z, false);
                since[0] = h.getTick();
                step[0] = 3;
            }
            if (step[0] == 3) {
                h.assertTrue(!level.areEntitiesLoaded(chunk.toLong()), "The old place is still loaded");
                level.setChunkForced(chunk.x, chunk.z, true);
                since[0] = h.getTick();
                step[0] = 4;
            }
            h.assertTrue(level.areEntitiesLoaded(chunk.toLong()) && h.getTick() - since[0] > 40, "The old place has not loaded again");
            level.setChunkForced(chunk.x, chunk.z, false);
            h.assertTrue(one(h, owner) == 1, "Companions: " + one(h, owner));
            var back = (CompanionEntity) level.getEntity(id);
            h.assertTrue(back != null && back.carriedCount("minecraft:diamond") == 5, "The bag was not kept");
        });
    }

    /** A walk to a chest far off cannot be put aside: it stops, or he appears by the player and walks straight back to it. */
    @GameTest(template = "tall_tree", batch = "call_chest", timeoutTicks = 300)
    public static void aSummonedOlegDoesNotWalkBackToHisWork(GameTestHelper h) {
        floor(h);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 24, 1, 24);
        var owner = owner(h, c, 3, 3);
        h.setBlock(new BlockPos(29, 1, 29), Blocks.CHEST);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 32));
        var order = CompanionEvents.executeAction(owner, "store_items", "all", 1);
        h.assertTrue(c.isWorking(), "No work to leave: " + order.message());
        h.assertTrue(summon(h, owner) == 1, "Summon refused");
        h.runAfterDelay(120, () -> {
            h.assertTrue(!c.isWorking() && c.distanceToSqr(owner) < 8 * 8 && c.carriedCount("minecraft:cobblestone") == 32,
                    "He went back to the chest: " + Math.sqrt(c.distanceToSqr(owner)) + " " + c.getLastTaskResult());
            h.succeed();
        });
    }

    /** The phrase stops the queue as «ко мне» does (CompanionLocalAnswers): the later steps of the order wait for «продолжай». */
    @GameTest(template = "tall_tree", batch = "call_plan", timeoutTicks = 600)
    public static void aCallKeepsTheLaterStepsOfTheOrder(GameTestHelper h) {
        floor(h);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 24, 1, 24);
        var owner = owner(h, c, 3, 3);
        c.setSearchRadius(16);
        for (int x = 18; x < 22; x++) h.setBlock(new BlockPos(x, 1, 24), Blocks.DIRT);
        c.setItem(0, new ItemStack(Items.OAK_LOG, 2));
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), owner.getUUID());
        link.submit(List.of(new PlannedAction("gather_dirt", 0, 3), new PlannedAction("craft_item", 0, 4, "minecraft:oak_planks"),
                new PlannedAction("give_items", 0, 4, "minecraft:oak_planks")), "gametest-call-plan", () -> false);
        long[] called = {-1};
        h.succeedWhen(() -> {
            if (called[0] < 0) {
                h.assertTrue(c.isWorking(), "Not digging yet: " + c.getLastTaskResult());
                link.markUrgent();
                link.cancelAll(false, false, true);
                h.assertTrue(summon(h, owner) == 1, "Summon refused");
                called[0] = h.getTick();
            }
            h.assertTrue(h.getTick() - called[0] >= 30, "The rest is on its way to him");
            var rest = c.takeDeferredPlan().stream().map(PlannedAction::type).toList();
            link.close();
            h.assertTrue(rest.contains("craft_item") && rest.contains("give_items"), "Lost steps, kept: " + rest);
        });
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c, int x, int z) {
        var owner = h.makeMockServerPlayerInLevel();
        var at = h.absolutePos(new BlockPos(x, 1, z));
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        return owner;
    }

    private static int summon(GameTestHelper h, ServerPlayer owner) {
        var ear = new net.minecraft.commands.CommandSource() {
            @Override public void sendSystemMessage(net.minecraft.network.chat.Component message) { said = message.getString(); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        try { return h.getLevel().getServer().getCommands().getDispatcher().execute("companion summon", owner.createCommandSourceStack().withSource(ear)); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { return -1; }
    }

    private static int one(GameTestHelper h, ServerPlayer owner) {
        int owned = 0;
        for (var level : h.getLevel().getServer().getAllLevels()) for (var entity : level.getAllEntities())
            if (entity instanceof CompanionEntity other && other.isAlive() && owner.getUUID().equals(other.getOwnerId())) owned++;
        return owned;
    }
}
