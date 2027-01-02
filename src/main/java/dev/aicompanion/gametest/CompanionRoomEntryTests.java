package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalAnswers;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRoomEntryTests {
    private static final BlockPos DOOR = new BlockPos(14, 6, 16);
    private static final BlockPos PLAYER = new BlockPos(16, 6, 16);

    @GameTest(template = "tall_tree", timeoutTicks = 480)
    public static void entersThroughAClosedDoorWhileThreatened(GameTestHelper h) {
        CompanionEntity companion = scene(h, false, true);
        var zombie = h.spawn(EntityType.ZOMBIE, 7, 6, 16);
        zombie.setInvulnerable(true);
        zombie.setTarget(companion);
        companion.setTarget(zombie);
        var result = say(h, companion, "Олег, заходи сюда и закрой дверь за собой");
        boolean[] opened = {false};
        h.onEachTick(() -> { if (open(h)) opened[0] = true; });
        h.startSequence()
                .thenWaitUntil(() -> assertEntered(h, companion, result))
                .thenIdle(25)
                .thenExecute(() -> {
                    h.assertTrue(opened[0] && !open(h), "The door did not open and stay closed behind him");
                    h.assertTrue(zombie.getX() < h.absolutePos(DOOR).getX() + 1, "The zombie followed him inside");
                })
                .thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 480)
    public static void entersAndClosesTheDoorThePlayerLeftOpen(GameTestHelper h) {
        CompanionEntity companion = scene(h, true, true);
        var result = say(h, companion, "Заходи внутрь дома");
        h.onEachTick(() -> {
            if (result.isDone() || open(h)) return;
            h.assertTrue(companion.getX() >= h.absolutePos(DOOR).getX(), "Door closed at " + companion.position());
        });
        h.succeedWhen(() -> assertEntered(h, companion, result));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 480)
    public static void staysInsideAndFollowsAgainWhenThePlayerLeaves(GameTestHelper h) {
        CompanionEntity companion = scene(h, false, true);
        var result = say(h, companion, "Олег заходи");
        var zombie = h.spawn(EntityType.ZOMBIE, 10, 6, 16);
        zombie.setNoAi(true);
        zombie.setInvulnerable(true);
        h.startSequence()
                .thenWaitUntil(() -> assertEntered(h, companion, result))
                .thenExecute(() -> {
                    companion.setTarget(zombie);
                    h.assertTrue(companion.getTarget() == null, "He targeted a zombie outside the shelter");
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    assertEntered(h, companion, result);
                    zombie.discard();
                    BlockPos outside = h.absolutePos(new BlockPos(5, 6, 16));
                    var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
                    player.teleportTo(outside.getX() + .5, outside.getY(), outside.getZ() + .5);
                })
                .thenWaitUntil(() -> h.assertTrue(companion.getX() < h.absolutePos(DOOR).getX(), "He did not follow the player out"))
                .thenSucceed();
    }

    /** A monster in the room with them is his to fight, though one outside stays no target while he waits inside. */
    @GameTest(template = "tall_tree", timeoutTicks = 480)
    public static void aZombieInTheRoomIsFoughtFromTheShelter(GameTestHelper h) {
        CompanionEntity companion = scene(h, false, true);
        var result = say(h, companion, "Олег, заходи");
        h.startSequence()
                .thenWaitUntil(() -> assertEntered(h, companion, result))
                .thenExecute(() -> {
                    var outside = h.spawn(EntityType.ZOMBIE, 10, 6, 16);
                    outside.setNoAi(true);
                    companion.setTarget(outside);
                    h.assertTrue(companion.getTarget() == null, "He targeted a zombie outside the shelter");
                    outside.discard();
                    var inside = h.spawn(EntityType.ZOMBIE, 17, 6, 15);
                    inside.setNoAi(true);
                    companion.setTarget(inside);
                    h.assertTrue(companion.getTarget() == inside, "A zombie in the room is no target of his");
                })
                .thenSucceed();
    }

    /** The wait inside does not hold him in the cell the player builds in (CompanionMakeRoom). */
    @GameTest(template = "tall_tree", timeoutTicks = 480)
    public static void stepsOutOfThePlayersBlockWhileWaitingInside(GameTestHelper h) {
        CompanionEntity companion = scene(h, false, true);
        var result = say(h, companion, "Олег, заходи");
        BlockPos cell = new BlockPos(16, 6, 17);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        Runnable place = () -> {
            BlockPos floor = h.absolutePos(cell.below());
            player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(floor).relative(Direction.UP, .5), Direction.UP, floor, false));
        };
        h.startSequence()
                .thenWaitUntil(() -> assertEntered(h, companion, result))
                .thenExecute(() -> {
                    Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(cell)), apart = at.add(0, 0, -2);
                    player.teleportTo(apart.x, apart.y, apart.z);
                    companion.teleportTo(at.x, at.y, at.z);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COBBLESTONE, 64));
                })
                .thenIdle(20)
                .thenExecute(place)
                .thenWaitUntil(() -> h.assertTrue(!companion.getBoundingBox().intersects(new AABB(h.absolutePos(cell))),
                        "The wait held him where the player builds: " + companion.position()))
                .thenIdle(20)
                .thenExecute(() -> {
                    place.run();
                    h.assertTrue(h.getBlockState(cell).is(Blocks.COBBLESTONE), "The block is not in: him at " + companion.position());
                })
                .thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 80)
    public static void disabledCommandStartsNoWorkAndLeavesDoorOpen(GameTestHelper h) {
        CompanionEntity companion = scene(h, true, true);
        CompanionEvents.setRoomEntry(companion, false);
        var result = say(h, companion, "А внутрь можешь зайти?");
        h.runAfterDelay(20, () -> {
            h.assertTrue(result.isDone() && result.join().report().contains("выключено"), "The order did not explain the switch");
            h.assertTrue(companion.activeWorkId() == 0, "The disabled order started work");
            h.assertTrue(open(h), "The disabled order closed the door");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 80)
    public static void openCourtyardIsNotARoom(GameTestHelper h) {
        CompanionEntity companion = scene(h, true, false);
        var result = say(h, companion, "Зайди в помещение");
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone() && result.join().report().contains("Не вижу"), "The courtyard was accepted as a room");
            h.assertTrue(companion.activeWorkId() == 0 && open(h), "The courtyard order started work or shut the door");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 80)
    public static void aPoweredDoorStaysOpen(GameTestHelper h) {
        CompanionEntity companion = scene(h, true, true);
        h.setBlock(DOOR.north(), Blocks.REDSTONE_BLOCK);
        var result = say(h, companion, "Олег, заходи сюда");
        h.succeedWhen(() -> {
            h.assertTrue(result.isDone() && result.join().report().contains("Не нашёл проходимую дверь"),
                    "He accepted an entrance whose door he cannot close");
            h.assertTrue(open(h) && h.getBlockState(DOOR).getValue(DoorBlock.POWERED), "He changed the powered door");
        });
    }

    @GameTest(template = "tall_tree")
    public static void commandsAndAbilitiesKeepTheRoomSwitchSeparate(GameTestHelper h) {
        for (String text : List.of("Олег заходи", "Заходи сюда", "Заходи внутрь дома", "А внутрь можешь зайти?", "Олег, зайди в комнату")) {
            h.assertTrue("companion enter_room".equals(CompanionLocalCommands.route(text, "Олег", List.of("дом"), true)), text);
        }
        h.assertTrue("companion summon".equals(CompanionLocalCommands.route("Иди ко мне", "Олег")), "Changed ordinary come");
        h.assertFalse("companion enter_room".equals(CompanionLocalCommands.route("Не заходи в дом", "Олег")), "Negation became an order");
        h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"enter_room\"}]")).size() == 1, "Valid model action discarded");
        try {
            CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"enter_room\",\"item\":\"дом\"}]"));
            h.fail("Model action accepted a target override");
        } catch (IllegalStateException refused) {
            h.assertTrue(CompanionPlanCodec.rejected(refused), "Unexpected refusal: " + refused.getMessage());
        }

        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        Set<String> enabled = abilities(command, phrase, true);
        Set<String> disabled = abilities(command, phrase, false);
        h.assertTrue(enabled.remove("захожу к тебе в помещение и закрываю за собой дверь") && enabled.equals(disabled),
                "The switch affected unrelated abilities or did not hide room entry");
        h.succeed();
    }

    private static Set<String> abilities(String command, String phrase, boolean enabled) {
        String answer = CompanionLocalAnswers.answer(command, phrase, "gametest-room-abilities",
                true, true, true, true, true, true, true, enabled);
        return java.util.Arrays.stream(answer.substring(answer.indexOf(": ") + 2, answer.length() - 1).split("; "))
                .map(line -> line.substring(line.indexOf(") ") + 2)).collect(Collectors.toSet());
    }

    private static void assertEntered(GameTestHelper h, CompanionEntity companion, CompletableFuture<CompanionPlanRunner.Outcome> result) {
        h.assertTrue(result.isDone(), "The order is still running: " + companion.getLastTaskResult());
        h.assertTrue(result.join().report().contains("Дверь закрыл"), result.join().report());
        h.assertTrue(companion.getX() >= h.absolutePos(DOOR).getX() + 1, "He stopped outside");
        h.assertFalse(open(h), "He left the door open");
    }

    private static boolean open(GameTestHelper h) { return h.getBlockState(DOOR).getValue(DoorBlock.OPEN); }

    private static CompletableFuture<CompanionPlanRunner.Outcome> say(GameTestHelper h, CompanionEntity companion, String text) {
        String command = CompanionLocalCommands.route(text, "Олег", List.of("дом"), true);
        h.assertTrue("companion enter_room".equals(command), "Wrong local command for " + text + ": " + command);
        var port = new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-room-entry", () -> false);
        return CompanionPlanRunner.run(CompanionLocalCommands.actions(command), port);
    }

    private static CompanionEntity scene(GameTestHelper h, boolean open, boolean roof) {
        for (int x = 4; x <= 24; x++) for (int z = 8; z <= 24; z++) {
            h.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
            for (int y = 6; y <= 9; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 14; x <= 18; x++) for (int z = 14; z <= 18; z++) {
            if (roof) h.setBlock(new BlockPos(x, 8, z), Blocks.GLASS);
            if (x == 14 || x == 18 || z == 14 || z == 18) {
                h.setBlock(new BlockPos(x, 6, z), Blocks.BRICKS);
                h.setBlock(new BlockPos(x, 7, z), Blocks.BRICKS);
            }
        }
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.OPEN, open);
        h.setBlock(DOOR, door);
        h.setBlock(DOOR.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 11, 6, 16);
        var player = h.makeMockServerPlayerInLevel();
        BlockPos at = h.absolutePos(PLAYER);
        player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        player.setInvulnerable(true);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setFollowing(false);
        companion.setSearchRadius(16);
        companion.setLifestyle(false, false);
        return companion;
    }
}
