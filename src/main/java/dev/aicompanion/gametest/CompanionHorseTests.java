package dev.aicompanion.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.AbilitySettings;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHorseTests {
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1000, batch = "oleg_horse")
    public static void mountsATameableHorseUsesARealSaddleAndRidesAfterThePlayer(GameTestHelper h) {
        var oleg = CompanionPetSearchTests.fixture(h, false, false);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(oleg.getOwnerId());
        var owned = h.spawn(EntityType.HORSE, 8, 3, 5);
        owned.setNoAi(true);
        owned.tameWithName(player);
        var wild = h.spawn(EntityType.HORSE, 15, 3, 8);
        wild.setNoAi(true);
        wild.setOnGround(true);
        var result = order(h, player, "Олег, приручи лошадь");
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, result.message());
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(oleg.getVehicle() == wild && !wild.isTamed(),
                        "Oleg did not walk to the wild horse and mount before taming: " + oleg.getLastTaskResult()
                                + ", Oleg at " + oleg.position() + ", wild horse at " + wild.position()
                                + ", horse on ground=" + wild.onGround() + ", Oleg on ground=" + oleg.onGround()
                                + ", vehicle=" + oleg.getVehicle() + ", temper=" + wild.getTemper()))
                .thenWaitUntil(() -> h.assertTrue(oleg.getVehicle() == null && wild.getTemper() == 5 && !wild.isTamed(),
                        "First attempt with no temper did not end with a buck"))
                .thenExecute(() -> wild.setTemper(wild.getMaxTemper()))
                .thenWaitUntil(() -> h.assertTrue(!oleg.hasActiveWorkOrder() && wild.isTamed(), oleg.getLastTaskResult()))
                .thenExecute(() -> {
                    h.assertTrue(oleg.getUUID().equals(wild.getOwnerUUID()), "The horse did not belong to Oleg");
                    h.assertTrue(player.getUUID().equals(owned.getOwnerUUID()), "Took the player's horse");
                    h.assertTrue(order(h, player, "Найди лошадь").message().contains("уже есть"), "Lost the existing horse");
                    order(h, player, "Сядь на лошадь");
                }).thenWaitUntil(() -> h.assertTrue(!oleg.hasActiveWorkOrder()
                                && oleg.getLastTaskResult().contains("седло") && !wild.isSaddled(), "Rode without obtaining a saddle"))
                .thenExecute(() -> {
                    oleg.setItem(0, new ItemStack(Items.SADDLE));
                    order(h, player, "Сядь на лошадь");
                }).thenWaitUntil(() -> h.assertTrue(oleg.getVehicle() == wild && wild.isSaddled() && !oleg.hasActiveWorkOrder(),
                        "Oleg did not saddle and mount his horse: " + oleg.getLastTaskResult()))
                .thenExecute(() -> {
                    h.assertTrue(oleg.getItem(0).isEmpty(), "Saddle was duplicated instead of moved");
                    wild.setNoAi(false);
                    var end = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(22, 3, 15)));
                    player.teleportTo(end.x, end.y, end.z);
                }).thenWaitUntil(() -> h.assertTrue(oleg.getVehicle() == wild && wild.distanceToSqr(player) <= 36,
                        "The saddled horse did not carry Oleg toward the player: rider=" + oleg.getVehicle() + ", distance=" + wild.distanceTo(player)))
                .thenExecute(() -> {
                    h.assertTrue(order(h, player, "Слезь с лошади").success() && !oleg.isPassenger(), "Oleg did not dismount on command");
                    var lastSeen = wild.blockPosition().toShortString();
                    wild.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    var location = order(h, player, "Где твоя лошадь?");
                    h.assertTrue(location.message().contains(lastSeen) && location.message().contains(wild.level().dimension().location().toString()),
                            "Did not remember the unloaded horse's last location: " + location.message());
                    h.assertTrue(order(h, player, "Найди лошадь").message().contains("уже есть"), "Could adopt a second horse while his was unloaded");
                }).thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800, batch = "horse_detour")
    public static void ridesAroundAnOverhangTooLowForTheRider(GameTestHelper h) {
        var riding = prepareRide(h);
        for (int x = 12; x <= 16; x++) for (int z = 6; z <= 10; z++) {
            h.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
        }
        riding.sequence.thenExecute(() -> movePlayer(h, riding.player, new BlockPos(21, 3, 8)))
                .thenWaitUntil(() -> h.assertTrue(riding.oleg.getVehicle() == riding.horse
                        && riding.horse.distanceToSqr(riding.player) <= 36,
                        "Oleg did not ride around the low roof: " + riding.oleg.autonomyLine()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800, batch = "horse_jump")
    public static void jumpsOntoAReachableLedgeWhileMounted(GameTestHelper h) {
        var riding = prepareRide(h);
        for (int x = 13; x < 24; x++) for (int z = 0; z < 24; z++) {
            h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        }
        riding.horse.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(0.96);
        boolean[] jumped = {false};
        h.onEachTick(() -> {
            if (riding.oleg.getVehicle() == riding.horse && riding.horse.getDeltaMovement().y > 0.55) jumped[0] = true;
        });
        riding.sequence.thenExecute(() -> movePlayer(h, riding.player, new BlockPos(21, 5, 8)))
                .thenWaitUntil(() -> h.assertTrue(jumped[0] && riding.horse.onGround() && riding.oleg.getVehicle() == riding.horse
                        && riding.horse.getBlockY() == h.absolutePos(new BlockPos(13, 5, 8)).getY()
                        && riding.horse.distanceToSqr(riding.player) <= 36,
                        "Oleg did not jump onto the ledge on horseback: " + riding.oleg.autonomyLine()
                                + ", jumped=" + jumped[0] + ", horse=" + riding.horse.position()))
                .thenSucceed();
    }

    private record Riding(GameTestSequence sequence, CompanionEntity oleg, ServerPlayer player, Horse horse) {}

    private static Riding prepareRide(GameTestHelper h) {
        var oleg = CompanionPetSearchTests.fixture(h, false, false);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(oleg.getOwnerId());
        var horse = h.spawn(EntityType.HORSE, 9, 3, 8);
        horse.setNoAi(true);
        horse.setOnGround(true);
        horse.setTemper(horse.getMaxTemper());
        oleg.setItem(0, new ItemStack(Items.SADDLE));
        order(h, player, "Приручи лошадь");
        var sequence = h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(horse.isTamed() && !oleg.hasActiveWorkOrder(), oleg.getLastTaskResult()))
                .thenExecute(() -> order(h, player, "Сядь на лошадь"))
                .thenWaitUntil(() -> h.assertTrue(oleg.getVehicle() == horse && !oleg.hasActiveWorkOrder(), oleg.getLastTaskResult()))
                .thenExecute(() -> horse.setNoAi(false));
        return new Riding(sequence, oleg, player, horse);
    }

    private static void movePlayer(GameTestHelper h, ServerPlayer player, BlockPos relative) {
        var at = Vec3.atBottomCenterOf(h.absolutePos(relative));
        player.teleportTo(at.x, at.y, at.z);
    }

    /**
     * The switch «Своя лошадь» off: «приручи лошадь» is refused with a wild horse in reach, no order starts and he stays on foot,
     * and «расскажи все умения» does not offer the horse. Without the check of the switch he walks off to tame it.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 100, batch = "oleg_horse_off")
    public static void switchedOffHeNeitherTamesNorOffersAHorse(GameTestHelper h) {
        var oleg = CompanionPetSearchTests.fixture(h, false, false);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(oleg.getOwnerId());
        var wild = h.spawn(EntityType.HORSE, 15, 3, 8);
        wild.setNoAi(true);
        oleg.setHorseEnabled(false);
        var result = order(h, player, "Олег, приручи лошадь");
        h.assertTrue(result.status() != CompanionActionResult.Status.ACCEPTED && !oleg.hasActiveWorkOrder(),
                "Took the horse order with the switch off: " + result.message());
        String abilities = CompanionLocalCommands.route("расскажи все умения", "Олег");
        h.assertTrue(!dev.aicompanion.client.CompanionAbilities.answer(abilities,
                        AbilitySettings.DEFAULT.with(AbilitySettings.Switch.HORSE, false)).contains("лошад"),
                "A disabled horse is advertised");
        h.assertTrue(dev.aicompanion.client.CompanionAbilities.answer(abilities).contains("лошад"),
                "The horse is missing while enabled");
        h.runAfterDelay(40, () -> {
            h.assertTrue(oleg.getVehicle() == null && !wild.isTamed(), "Went for the horse with the switch off");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void validatesHorseCommandsAndModelPlans(GameTestHelper h) {
        h.assertValueEqual(action(h, "Олег, давай заведём коня").type(), "tame_horse", "taming");
        h.assertValueEqual(action(h, "Поезжай за мной верхом").type(), "ride_horse", "riding");
        h.assertValueEqual(action(h, "Спешься").type(), "dismount_horse", "dismounting");
        h.assertValueEqual(action(h, "Где наш конь?").item(), "horse", "location");
        for (String name : new String[]{"tame_horse", "ride_horse", "dismount_horse"}) {
            var valid = CompanionPlanCodec.parsePlan(plan(name, "", 1));
            h.assertTrue(valid.size() == 1 && valid.getFirst().type().equals(name), "Rejected " + name);
        }
        try {
            CompanionPlanCodec.parsePlan(plan("ride_horse", "minecraft:saddle", 2));
            h.fail("Accepted a malformed horse order");
        } catch (IllegalStateException expected) {
            h.succeed();
        }
    }

    private static JsonArray plan(String action, String item, int count) {
        var step = new JsonObject();
        step.addProperty("action", action);
        step.addProperty("item", item);
        step.addProperty("count", count);
        var result = new JsonArray();
        result.add(step);
        return result;
    }

    private static dev.aicompanion.client.PlannedAction action(GameTestHelper h, String line) {
        String parsed = CompanionLocalCommands.route(line, "Олег");
        h.assertTrue(parsed != null, "Local command not understood: " + line);
        return CompanionLocalCommands.action(parsed);
    }

    private static CompanionActionResult order(GameTestHelper h, ServerPlayer player, String line) {
        var action = action(h, line);
        return CompanionEvents.executeAction(player, action.type(), action.item(), action.count());
    }
}
