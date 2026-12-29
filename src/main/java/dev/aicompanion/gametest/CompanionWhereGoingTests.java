package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * «Куда идёшь?»: a local question, answered at once from what the server knows of his walk (no model, no new setting): the
 * destination and the blocks left on the way when he walks somewhere for a task, «Никуда» when he stands, and never a made-up place.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWhereGoingTests {
    private static final String COMMAND = "companion where_going";
    private static final Pattern DISTANCE = Pattern.compile("(\\d+) блок(?:а|ов)?\\.$");

    /** The question alone, with or without his name, «ё», the mark or the case; a phrase that only holds the words is not it. */
    @GameTest(template = "empty")
    public static void theQuestionIsLocalAndALongerPhraseIsNot(GameTestHelper h) {
        for (String phrase : List.of("куда идёшь?", "Куда идешь", "куда пошёл?", "куда пошел", "ты куда?", "Ты куда", "куда направляешься?",
                "Олег, куда идёшь?", "олег куда идешь", "Олег, ты куда?", "КУДА ТЫ ИДЁШЬ?!", "а куда ты идёшь?", "куда это ты идёшь", "куда ты пошёл",
                "куда ты?", "Куда собрался?", "куда бежишь", "куда идёшь, Олег?", "Куда ты идёшь, олег"))
            h.assertTrue(COMMAND.equals(CompanionLocalCommands.route(phrase, "Олег", List.of(), false)),
                    "«" + phrase + "» went to " + CompanionLocalCommands.route(phrase, "Олег", List.of(), false));
        for (String phrase : List.of("куда идёшь, давай быстрее", "скажи куда идёшь и потом копай", "куда идти?", "иди куда хочешь",
                "куда ты дел мои вещи", "Олег, иди домой", "не знаю, куда идёшь", "куда идёшь, спрашиваю", "куда собрался, не скажу", "куда ты дел кирку, Олег"))
            h.assertTrue(!COMMAND.equals(CompanionLocalCommands.route(phrase, "Олег", List.of(), false)),
                    "«" + phrase + "» was swallowed as the question");
        h.assertTrue(!CompanionLocalCommands.cancelsPlans(COMMAND), "A question drops the plans in the queue");
        h.assertTrue("where_going".equals(CompanionLocalCommands.action(COMMAND).type()), "The command is not the question's action");
        h.succeed();
    }

    /** Standing: «Никуда», with what he does there; asked of one who follows, of one who waits, and of one at work in place. */
    @GameTest(template = "empty")
    public static void standingHeAnswersNowhere(GameTestHelper h) {
        CompanionEntity c = spawn(h, 8, 8);
        c.setFollowing(false);
        String waits = ask(h, c);
        h.assertTrue(waits.startsWith("Никуда") && !DISTANCE.matcher(waits).find(), "Waiting: " + waits);
        c.setFollowing(true);
        String follows = ask(h, c);
        h.assertTrue(follows.startsWith("Никуда") && follows.contains("рядом"), "Following: " + follows);
        // «Рядом» is said only near: a hundred blocks off he stands «здесь», and says how far the player is.
        ServerPlayer owner = player(h, c);
        owner.teleportTo(owner.getX() + 30, owner.getY(), owner.getZ());
        String far = ask(h, c);
        h.assertTrue(far.startsWith("Никуда, стою здесь, ") && !far.contains("рядом") && far.matches(".* \\d+ блок(?:а|ов)? от тебя\\."), "Far from the player: " + far);
        h.succeed();
    }

    /** A marker far away: the walk's own name and the blocks left to it, counted from where he stands now. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void onTheWayToAMarkerHeNamesItAndTheDistance(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h, 8, 8);
        BlockPos marker = h.absolutePos(new BlockPos(80, 1, 8));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дача", h.getLevel().dimension(), marker, 1);
        h.assertTrue(CompanionEvents.executeAction(player(h, c), "go_to_place", "даче", 1).success(), "The walk was refused");
        h.succeedWhen(() -> {
            String said = ask(h, c);
            h.assertTrue(said.startsWith("К метке «дача», "), "Not the marker yet: " + said);
            assertDistance(h, said, c, marker, 20);
        });
    }

    /** The home he knows: «Домой» and the blocks left. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void onTheWayHomeHeSaysHome(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h, 8, 8);
        ServerPlayer owner = player(h, c);
        BlockPos home = h.absolutePos(new BlockPos(80, 1, 8));
        owner.teleportTo(home.getX() + .5, home.getY(), home.getZ() + .5);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        h.assertTrue(CompanionEvents.executeAction(owner, "go_to_place", "дом", 1).success(), "The walk home was refused");
        h.succeedWhen(() -> {
            String said = ask(h, c);
            h.assertTrue(said.startsWith("Домой, "), "Not the way home yet: " + said);
            assertDistance(h, said, c, owner.blockPosition(), 20);
        });
    }

    /** Following a player who is far: «К тебе», and no distance, the player is the one asking. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void followingAFarPlayerHeSaysToYou(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h, 8, 8);
        ServerPlayer owner = player(h, c);
        BlockPos far = h.absolutePos(new BlockPos(40, 1, 8));
        owner.teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        c.setFollowing(true);
        h.succeedWhen(() -> {
            String said = ask(h, c);
            h.assertTrue(said.equals("К тебе."), "Not towards the player yet: " + said);
        });
    }

    /**
     * The pickaxe order with a stone far away: he is going for stone, and the blocks left are counted to the block he chose
     * (the template's own stone under the floor may be nearer than the one set here, so only the order of the number is checked).
     */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void onTheWayForStoneHeSaysSo(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h, 8, 8);
        BlockPos stone = h.absolutePos(new BlockPos(56, 1, 12));
        for (BlockPos pos : BlockPos.betweenClosed(stone, stone.offset(1, 1, 1))) h.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        c.setSearchRadius(60);
        h.assertTrue(CompanionEvents.executeAction(player(h, c), "gather_stone", "", 4).success(), "The order was refused");
        h.succeedWhen(() -> {
            String said = ask(h, c);
            h.assertTrue(said.startsWith("За камнем, "), "Not for the stone yet: " + said);
            Matcher number = DISTANCE.matcher(said);
            h.assertTrue(number.find() && Integer.parseInt(number.group(1)) >= 20 && Integer.parseInt(number.group(1)) <= 60, "The distance is off: " + said);
        });
    }

    /** «Стой» in the middle of the walk: the far walk's goal is left behind, and he does not claim a walk he is not on. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void afterStopHeIsGoingNowhere(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h, 8, 8);
        BlockPos marker = h.absolutePos(new BlockPos(80, 1, 8));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дача", h.getLevel().dimension(), marker, 1);
        h.assertTrue(CompanionEvents.executeAction(player(h, c), "go_to_place", "даче", 1).success(), "The walk was refused");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(ask(h, c).startsWith("К метке «дача», "), "Not walking yet: " + ask(h, c)))
                .thenExecute(() -> h.assertTrue(CompanionEvents.executeAction(player(h, c), "wait", "", 1).success(), "The stop was refused"))
                .thenExecuteAfter(20, () -> {
                    String said = ask(h, c);
                    h.assertTrue(said.startsWith("Никуда"), "He still claims a walk after the stop: " + said);
                })
                .thenSucceed();
    }

    /** The question changes nothing: the order, its stage and the walk go on as they were, and the distance keeps falling. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theQuestionLeavesTheWalkAlone(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h, 8, 8);
        BlockPos marker = h.absolutePos(new BlockPos(80, 1, 8));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дача", h.getLevel().dimension(), marker, 1);
        h.assertTrue(CompanionEvents.executeAction(player(h, c), "go_to_place", "даче", 1).success(), "The walk was refused");
        long[] work = new long[1];
        String[] stage = new String[1];
        double[] before = new double[1];
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(ask(h, c).startsWith("К метке «дача», "), "Not walking yet: " + ask(h, c)))
                .thenExecute(() -> {
                    work[0] = c.activeWorkId(); stage[0] = c.workPhase(); before[0] = c.distanceToSqr(Vec3.atCenterOf(marker));
                    for (int i = 0; i < 3; i++) ask(h, c);
                })
                .thenExecuteAfter(30, () -> {
                    h.assertTrue(c.activeWorkId() == work[0] && c.isWorking() && c.workPhase().equals(stage[0]), "The question touched the order: " + c.workPhase() + " " + c.getLastTaskResult());
                    h.assertTrue(!c.getNavigation().isDone() && c.distanceToSqr(Vec3.atCenterOf(marker)) < before[0], "The walk stopped or turned back");
                    h.assertTrue(ask(h, c).startsWith("К метке «дача», "), "The answer changed: " + ask(h, c));
                })
                .thenSucceed();
    }

    /** Hunting an animal: the animal is prey, not an enemy. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void huntingAnAnimalSaysPrey(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h, 8, 8);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        c.setSearchRadius(60);
        h.spawn(EntityType.COW, 50, 1, 8).setNoAi(true);
        h.assertTrue(CompanionEvents.executeAction(player(h, c), "hunt_animals", "minecraft:cow", 1).success(), "The hunt was refused");
        h.succeedWhen(() -> {
            String said = ask(h, c);
            h.assertTrue(said.contains("добыч") && !said.contains("врагом"), "Prey is not told: " + said);
        });
    }

    /** His companion is not there: the question does not make a new one. */
    @GameTest(template = "empty")
    public static void theQuestionCreatesNobody(GameTestHelper h) {
        // A player of his own: the mock players of the other tests share one profile.
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-stranger"), false);
        var stranger = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, stranger, cookie);
        // The login gave the player a companion; with him gone (an unloaded chunk looks the same) the question must not make another.
        var first = CompanionEvents.getOwnedCompanion(stranger);
        h.assertTrue(first != null, "The login gave no companion");
        first.discard();
        var result = CompanionEvents.executeAction(stranger, "where_going", "", 1);
        h.assertTrue(!result.success(), "Answered without a companion: " + result.message());
        h.assertTrue(h.getLevel().getEntities(AICompanionMod.COMPANION.get(), h.getBounds().inflate(1), e -> true).isEmpty(), "The question made a companion");
        h.succeed();
    }

    /** A fight: the enemy is named. */
    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void inAFightHeNamesTheEnemy(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h, 8, 8);
        var zombie = h.spawn(EntityType.ZOMBIE, 30, 1, 8);
        zombie.setNoAi(true);
        c.setTarget(zombie);
        String said = ask(h, c);
        h.assertTrue(said.contains("«" + zombie.getName().getString() + "»"), "The enemy is not named: " + said);
        h.succeed();
    }

    /**
     * DONOW: «что ты делаешь?» is asked of the server past the task queue, like «куда идёшь?», and says what he does now — standing,
     * at work, with the guitar — never «Сохранённого заказа на кирки пока нет»; «как там кирки?» still asks after the pickaxe order.
     * «Куда идёшь?» by the guitar names it too.
     */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void whatAreYouDoingSaysWhatHeDoes(GameTestHelper h) {
        for (String phrase : List.of("что ты делаешь?", "Олег, чем ты занят?", "что ты сейчас делаешь", "как идёт работа?"))
            h.assertTrue((COMMAND + " now").equals(CompanionLocalCommands.route(phrase, "Олег", List.of(), false)),
                    "«" + phrase + "» went to " + CompanionLocalCommands.route(phrase, "Олег", List.of(), false));
        h.assertTrue("companion goal status".equals(CompanionLocalCommands.route("как там кирки?", "Олег", List.of(), false)), "«как там кирки?» changed");
        h.assertTrue(!CompanionLocalCommands.cancelsPlans(COMMAND + " now"), "The question drops the plans in the queue");
        arena(h);
        CompanionEntity c = spawn(h, 8, 8);
        ServerPlayer owner = player(h, c);
        String idle = now(h, c);
        h.assertTrue(!idle.contains("кирк"), "Standing: " + idle);
        h.assertTrue(CompanionEvents.executeAction(owner, "goal_status", "", 1).message().contains("кирки"), "«как там кирки?» lost the order's answer");
        String none = CompanionEvents.executeAction(owner, "goal_status", "", 1).message();
        h.assertTrue(none.startsWith("Долгой цели нет"), "«Как там цель?» with nothing saved: " + none);
        BlockPos stone = h.absolutePos(new BlockPos(30, 1, 12));
        for (BlockPos pos : BlockPos.betweenClosed(stone, stone.offset(1, 1, 1))) h.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        c.setSearchRadius(40);
        h.assertTrue(CompanionEvents.executeAction(owner, "gather_stone", "", 4).success(), "The order was refused");
        String working = now(h, c);
        h.assertTrue(working.startsWith("Сейчас делаю ") && !working.contains("кирк"), "At work: " + working);
        h.assertTrue(CompanionEvents.executeAction(owner, "wait", "", 1).success(), "The stop was refused");
        h.assertTrue(CompanionEvents.executeAction(owner, "campfire_song", "", 1).success() && c.campfire().active(), "The guitar was refused");
        h.succeedWhen(() -> {
            h.assertTrue(c.campfirePose() == dev.aicompanion.entity.CompanionCampfire.PLAYING, "Not playing yet");
            String playing = now(h, c);
            h.assertTrue(playing.equals("Играю на гитаре."), "With the guitar: " + playing);
            String where = ask(h, c);
            h.assertTrue(where.startsWith("Никуда") && where.contains("гитар"), "«Куда идёшь?» with the guitar: " + where);
        });
    }

    /** Hunting an animal he hunts it, not fights it. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void whatAreYouDoingWhileHuntingSaysHunting(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h, 8, 8);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        c.setSearchRadius(60);
        h.spawn(EntityType.COW, 50, 1, 8).setNoAi(true);
        h.assertTrue(CompanionEvents.executeAction(player(h, c), "hunt_animals", "minecraft:cow", 1).success(), "The hunt was refused");
        h.succeedWhen(() -> {
            h.assertTrue(c.getTarget() != null, "No prey yet");
            String said = now(h, c);
            h.assertTrue(said.startsWith("Охочусь на «"), "Hunting: " + said);
        });
    }

    private static String now(GameTestHelper h, CompanionEntity c) {
        var result = CompanionEvents.executeAction(player(h, c), "where_going", "now", 1);
        h.assertTrue(result.success() && !result.message().isBlank(), "The question was refused: " + result.message());
        return result.message();
    }

    private static void assertDistance(GameTestHelper h, String said, CompanionEntity c, BlockPos to, int atLeast) {
        Matcher number = DISTANCE.matcher(said);
        h.assertTrue(number.find(), "No distance: " + said);
        long shown = Long.parseLong(number.group(1));
        long real = Math.round(Math.sqrt(c.distanceToSqr(Vec3.atCenterOf(to))));
        h.assertTrue(shown >= atLeast && Math.abs(shown - real) <= 3, "«" + said + "», the real distance " + real);
    }

    private static String ask(GameTestHelper h, CompanionEntity c) {
        var result = CompanionEvents.executeAction(player(h, c), "where_going", "", 1);
        h.assertTrue(result.success(), "The question was refused: " + result.message());
        return result.message();
    }

    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 40; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
    }

    /** He at the given column, the owner three blocks off him; the markers of an earlier test are not his. */
    private static CompanionEntity spawn(GameTestHelper h, int x, int z) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), x, 1, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x - 3, 1, z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        companion.setFollowing(false);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        for (var marker : store.all(owner.getUUID())) store.remove(owner.getUUID(), marker.id());
        return companion;
    }

    private static ServerPlayer player(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }
}
