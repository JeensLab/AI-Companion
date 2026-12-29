package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Donkey, mule, llama and camel by the same orders as the horse. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMountTests {
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800, batch = "mount_donkey")
    public static void tamesADonkeySaddlesItAndKeepsOneMount(GameTestHelper h) {
        var oleg = CompanionPetSearchTests.fixture(h, false, false);
        var player = player(h, oleg);
        var theirs = still(h, EntityType.DONKEY, 10, 8);
        theirs.tameWithName(player);
        var horse = still(h, EntityType.HORSE, 11, 12);
        var wild = still(h, EntityType.DONKEY, 15, 8);
        wild.setTemper(wild.getMaxTemper());
        accepted(h, player, "Олег, приручи осла");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(wild.isTamed() && !oleg.hasActiveWorkOrder(), oleg.getLastTaskResult()))
                .thenExecute(() -> {
                    h.assertTrue(oleg.getUUID().equals(wild.getOwnerUUID()), "The donkey is not his");
                    h.assertTrue(player.getUUID().equals(theirs.getOwnerUUID()) && !horse.isTamed(), "Took another animal");
                    h.assertTrue(order(h, player, "Приручи лошадь").message().contains("свой осёл"), "A second mount");
                    String camel = order(h, player, "Садись на верблюда").message();
                    h.assertTrue(camel.contains("свой осёл") && !oleg.hasActiveWorkOrder(), camel);
                    h.assertTrue(order(h, player, "Где мой осел?").message().contains("видел осла"), "Lost the donkey");
                    oleg.setItem(0, new ItemStack(Items.SADDLE));
                    accepted(h, player, "Садись на осла");
                })
                .thenWaitUntil(() -> h.assertTrue(oleg.getVehicle() == wild && wild.isSaddled() && !oleg.hasActiveWorkOrder(),
                        oleg.getLastTaskResult()))
                .thenExecute(() -> h.assertTrue(order(h, player, "Слезь с осла").success() && !oleg.isPassenger(), "Did not get off"))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1000, batch = "mount_camel")
    public static void leavesSomeonesCamelsAndRidesAFreeOne(GameTestHelper h) {
        var oleg = CompanionPetSearchTests.fixture(h, false, false);
        var player = player(h, oleg);
        var saddled = still(h, EntityType.CAMEL, 11, 4);
        saddled.equipSaddle(new ItemStack(Items.SADDLE), null);
        var named = still(h, EntityType.CAMEL, 11, 13);
        named.setCustomName(Component.literal("Горбунок"));
        h.runAfterDelay(5, () -> {
            h.assertTrue(order(h, player, "Приручи верблюда").status() != CompanionActionResult.Status.ACCEPTED, "Took someone's camel");
            var free = still(h, EntityType.CAMEL, 15, 8);
            h.startSequence().thenIdle(5)
                    .thenExecute(() -> accepted(h, player, "Садись на верблюда"))
                    .thenWaitUntil(() -> h.assertTrue(!oleg.hasActiveWorkOrder() && oleg.getLastTaskResult().contains("седло")
                            && !free.isSaddled(), oleg.getLastTaskResult()))
                    .thenExecute(() -> {
                        oleg.setItem(0, new ItemStack(Items.SADDLE));
                        accepted(h, player, "Садись на верблюда");
                    })
                    .thenWaitUntil(() -> h.assertTrue(oleg.getVehicle() == free && free.isSaddled() && !oleg.hasActiveWorkOrder(),
                            oleg.getLastTaskResult() + " at " + oleg.position() + ", camel " + free.position()))
                    .thenExecute(() -> {
                        h.assertTrue(oleg.getUUID().equals(free.getOwnerUUID()) && oleg.getItem(0).isEmpty(), "Not claimed with his saddle");
                        free.setNoAi(false);
                        var end = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(21, 3, 18)));
                        player.teleportTo(end.x, end.y, end.z);
                    })
                    .thenWaitUntil(() -> h.assertTrue(oleg.getVehicle() == free && free.distanceToSqr(player) <= 49,
                            "The camel did not carry him: rider=" + oleg.getVehicle() + ", distance=" + free.distanceTo(player)))
                    .thenExecute(() -> h.assertTrue(order(h, player, "Спешься").success() && !oleg.isPassenger(), "Did not get off"))
                    .thenSucceed();
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800, batch = "mount_llama")
    public static void tamesALlamaAndLeadsItOnARealLead(GameTestHelper h) {
        var oleg = CompanionPetSearchTests.fixture(h, false, false);
        var player = player(h, oleg);
        var trader = still(h, EntityType.TRADER_LLAMA, 10, 8);
        var wild = still(h, EntityType.LLAMA, 14, 8);
        wild.setTemper(wild.getMaxTemper());
        accepted(h, player, "Приручи ламу");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(wild.isTamed() && !oleg.hasActiveWorkOrder(), oleg.getLastTaskResult()))
                .thenExecute(() -> {
                    h.assertTrue(!trader.isTamed() && oleg.getLastTaskResult().contains("веди ламу"), oleg.getLastTaskResult());
                    accepted(h, player, "Садись на ламу");
                })
                .thenWaitUntil(() -> h.assertTrue(!oleg.hasActiveWorkOrder() && oleg.getLastTaskResult().contains("поводок"),
                        oleg.getLastTaskResult()))
                .thenExecute(() -> {
                    h.assertTrue(!wild.isLeashed() && !oleg.isPassenger(), "Led it without a lead");
                    oleg.setItem(0, new ItemStack(Items.LEAD));
                    accepted(h, player, "Веди ламу");
                })
                .thenWaitUntil(() -> h.assertTrue(wild.getLeashHolder() == oleg && !oleg.hasActiveWorkOrder(), oleg.getLastTaskResult()))
                .thenExecute(() -> {
                    h.assertTrue(!oleg.isPassenger() && leads(oleg) == 0, "Mounted the llama or kept the lead");
                    h.assertTrue(CompanionEvents.executeAction(player, "stop", "", 1).success(), "stop");
                    h.assertTrue(!wild.isLeashed() && leads(oleg) == 1, "«Стоп» did not give the lead back: " + leads(oleg));
                    accepted(h, player, "Веди ламу");
                })
                .thenWaitUntil(() -> h.assertTrue(wild.getLeashHolder() == oleg && !oleg.hasActiveWorkOrder(), oleg.getLastTaskResult()))
                .thenExecute(() -> {
                    String left = order(h, player, "Отпусти ламу").message();
                    h.assertTrue(left.contains("ламу") && !wild.isLeashed() && leads(oleg) == 1, left);
                    accepted(h, player, "Веди ламу");
                })
                .thenWaitUntil(() -> h.assertTrue(wild.getLeashHolder() == oleg && !oleg.hasActiveWorkOrder(), oleg.getLastTaskResult()))
                .thenExecute(() -> {
                    oleg.setHorseEnabled(false);
                    h.assertTrue(!wild.isLeashed() && leads(oleg) == 1, "The switch left the llama on the lead");
                    h.assertTrue(order(h, player, "Веди ламу").status() != CompanionActionResult.Status.ACCEPTED, "Switched off");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void understandsMountOrdersWholeOrNotAtAll(GameTestHelper h) {
        String[][] orders = {
                {"Приручи осла", "tame_horse", "donkey"}, {"Приручи мула", "tame_horse", "mule"}, {"Приручи ламу", "tame_horse", "llama"},
                {"Приручи верблюда", "tame_horse", "camel"}, {"Садись на осла", "ride_horse", "donkey"}, {"Садись на мула", "ride_horse", "mule"},
                {"Садись на ламу", "ride_horse", "llama"}, {"Садись на верблюда", "ride_horse", "camel"}, {"Веди ламу", "ride_horse", "llama"}};
        for (String[] order : orders) {
            var action = CompanionLocalCommands.action(CompanionLocalCommands.route("Олег, " + order[0].toLowerCase(), "Олег"));
            h.assertTrue(action.type().equals(order[1]) && action.item().equals(order[2]), order[0] + " -> " + action);
        }
        for (String line : new String[]{"не приручай осла", "не садись на верблюда", "садись на верблюда?", "ты приручил мула?",
                "я приручил ламу", "приручи двух ослов", "приручи осла и построй дом", "садись на верблюда и копай"}) {
            String parsed = CompanionLocalCommands.route(line, "Олег");
            h.assertTrue(parsed == null || !parsed.contains("_horse"), line + " -> " + parsed);
        }
        h.succeed();
    }

    private static <T extends Mob> T still(GameTestHelper h, EntityType<T> type, int x, int z) {
        var animal = h.spawn(type, x, 3, z);
        animal.setNoAi(true);
        animal.setOnGround(true);
        return animal;
    }

    private static int leads(CompanionEntity oleg) {
        int count = 0;
        for (int i = 0; i < oleg.getContainerSize(); i++) if (oleg.getItem(i).is(Items.LEAD)) count += oleg.getItem(i).getCount();
        return count;
    }

    private static ServerPlayer player(GameTestHelper h, CompanionEntity oleg) {
        return h.getLevel().getServer().getPlayerList().getPlayer(oleg.getOwnerId());
    }

    private static void accepted(GameTestHelper h, ServerPlayer player, String line) {
        var result = order(h, player, line);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, line + ": " + result.message());
    }

    private static CompanionActionResult order(GameTestHelper h, ServerPlayer player, String line) {
        String parsed = CompanionLocalCommands.route(line, "Олег");
        h.assertTrue(parsed != null, "Local command not understood: " + line);
        var action = CompanionLocalCommands.action(parsed);
        return CompanionEvents.executeAction(player, action.type(), action.item(), action.count());
    }
}
