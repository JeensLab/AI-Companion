package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionCampfire;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMusicLibrary;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;


import static dev.aicompanion.gametest.MusicTestKit.FIRE;
import static dev.aicompanion.gametest.MusicTestKit.GROUND;
import static dev.aicompanion.gametest.MusicTestKit.campfires;
import static dev.aicompanion.gametest.MusicTestKit.count;
import static dev.aicompanion.gametest.MusicTestKit.gazeGround;
import static dev.aicompanion.gametest.MusicTestKit.ground;
import static dev.aicompanion.gametest.MusicTestKit.oneSongFolder;
import static dev.aicompanion.gametest.MusicTestKit.owner;
import static dev.aicompanion.gametest.MusicTestKit.spawn;
import static dev.aicompanion.gametest.MusicTestKit.tune;

/**
 * The evening by the fire: he sits down by a lit campfire and plays his own tunes, by request or on his own, and stops for any order.
 * Every test that lays its ground has a batch of its own: the evening watches for monsters twelve blocks round, which reaches into
 * the next arenas of a shared batch, where other tests keep zombies.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCampfireTests {
    /** The half minute by the fire after which he would begin by himself (CompanionCampfire.LINGER_TICKS). */
    private static final int LINGER = 20 * 30;

    /**
     * «Сыграй» by a lit fire: he sits down across the fire from the player and the guitar sounds; his eyes stay on the fire though the
     * player looks at him, and his face follows the tune. «Стоп» puts the guitar away, the fire stays.
     */
    @GameTest(template = "empty", batch = "campfire_request", timeoutTicks = 600)
    public static void asksToPlayByALitFire(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        var result = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(result.success() && c.campfire().active(), "Not taken: " + result.message());
        String[] reply = {null};
        h.onEachTick(() -> {
            // The player stares at him the whole time: that alone used to turn his eyes to the player.
            player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, c.getEyePosition());
            if (reply[0] != null || c.campfirePose() != CompanionCampfire.PLAYING || c.campfire().playedTicks() < 30) return;
            var fire = h.absoluteVec(FIRE.getCenter());
            float toFire = (float) (net.minecraft.util.Mth.atan2(fire.z - c.getZ(), fire.x - c.getX()) * net.minecraft.util.Mth.RAD_TO_DEG) - 90F;
            h.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(c.getYHeadRot() - toFire)) < 25 && Math.abs(net.minecraft.util.Mth.wrapDegrees(c.yBodyRot - toFire)) < 10,
                    "Not facing the fire: head " + c.getYHeadRot() + ", body " + c.yBodyRot + ", fire at " + toFire);
            var tune = tune(c);
            // The folder is empty, and the client is told a recording of the JAR, not a Minecraft disc.
            h.assertTrue(tune.soundId().startsWith("aicompanion:guitar_builtin/") && c.campfireTune().equals(tune.soundId()),
                    "An empty folder did not play a built-in recording: " + tune + ", synced " + c.campfireTune());
            h.assertTrue(c.expression() == (tune.mood() >= 500 ? dev.aicompanion.CompanionExpression.PLEASED : dev.aicompanion.CompanionExpression.CALM),
                    "Face " + c.expression() + " for «" + tune.title() + "»");
            h.assertTrue(c.distanceToSqr(fire) <= 3.2 * 3.2, "He plays away from the fire: " + c.position());
            // Round the fire to the seat and the first bars: seconds, not the walk's twenty-second limit.
            h.assertTrue(h.getTick() < 20 * 14, "Took " + h.getTick() + " ticks to sit down and play");
            h.assertTrue(c.distanceToSqr(player) >= 2.5 * 2.5, "He sat on the player's side, not across the fire: " + c.position());
            reply[0] = CompanionEvents.executeAction(player, "stop", "", 1).message();
        });
        h.succeedWhen(() -> {
            h.assertTrue(reply[0] != null, "Never sat down and played: pose " + c.campfirePose() + ", played " + c.campfire().playedTicks() + ", ended " + c.campfire().ended());
            h.assertTrue(!c.campfire().active() && c.campfirePose() == CompanionCampfire.STANDING, "The guitar is still out after «стоп»");
            h.assertTrue("Ладно, убираю гитару.".equals(reply[0]), "Stop reply: " + reply[0]);
            h.assertTrue(CampfireBlock.isLitCampfire(h.getBlockState(FIRE)), "The fire is gone");
        });
    }

    /**
     * Another order over an accepted guitar is heard, not silent (#264, stream 29.11: «давай, давай» took him off on a walk and the
     * guitar he had just promised was gone without a word). The order still comes first; «стоп» keeps its own line, asking for the
     * music again or an order with no guitar out says nothing of it.
     */
    @GameTest(template = "empty", batch = "campfire_request", timeoutTicks = 100)
    public static void anotherOrderOverTheGuitarIsSaid(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "", 1).success() && c.campfire().active(), "The guitar was not taken");
        int serial = c.autonomyLineSerial();
        CompanionEvents.executeAction(player, "campfire_song", "next", 1);
        h.assertTrue(c.campfire().active() && c.autonomyLineSerial() == serial, "Asking for the music again was heard as a switch: " + c.autonomyLine());
        String reply = CompanionEvents.executeAction(player, "follow", "", 1).message();
        h.assertTrue(!c.campfire().active(), "The guitar is still out after another order");
        h.assertTrue(c.autonomyLineSerial() == serial + 1 && "Ладно, гитару потом.".equals(c.autonomyLine()), "No word of the guitar: " + c.autonomyLine());
        h.assertTrue("Следую за тобой.".equals(reply), "The order's own reply changed: " + reply);
        CompanionEvents.executeAction(player, "wait", "", 1);
        h.assertTrue(c.autonomyLineSerial() == serial + 1, "An order with no guitar out spoke of it: " + c.autonomyLine());
        h.succeed();
    }

    /**
     * From one tune to the next he stays where he sat down: no standing up, no other seat (owner 09.11: he moved between tunes). The
     * player stands up on a mound six blocks off, out of a walk's reach: the following's «too far, no way» must not take him off his seat.
     */
    @GameTest(template = "empty", batch = "campfire_seat", timeoutTicks = 20 * 280)
    public static void staysOnHisSeatFromTuneToTune(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        for (int y = GROUND + 1; y <= GROUND + 2; y++) h.setBlock(new BlockPos(12, y, 16), Blocks.BEDROCK);
        CompanionEntity c = spawn(h, 9, 18, 12, 16);
        ServerPlayer player = owner(h, c);
        var mound = h.absoluteVec(new net.minecraft.world.phys.Vec3(12.5, GROUND + 3, 16.5));
        player.teleportTo(mound.x, mound.y, mound.z);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "", 1).success(), "Not taken");
        net.minecraft.world.phys.Vec3[] seat = {null};
        String[] first = {null}, trace = {""};
        boolean[] next = {false};
        double[] moved = {0};
        int[] lastPose = {-1};
        h.onEachTick(() -> {
            if (next[0]) return;
            int pose = c.campfirePose();
            if (pose != lastPose[0]) { trace[0] += h.getTick() + ":" + pose + "@" + c.blockPosition().toShortString() + " "; lastPose[0] = pose; }
            if (seat[0] == null) {
                if (pose == CompanionCampfire.PLAYING) { seat[0] = c.position(); first[0] = c.campfire().tuneTitle(); }
                return;
            }
            moved[0] = Math.max(moved[0], c.position().distanceTo(seat[0]));
            h.assertTrue(c.campfire().active() && pose != CompanionCampfire.STANDING, "Stood up between tunes: " + trace[0] + " ended " + c.campfire().ended());
            if (pose == CompanionCampfire.PLAYING && !c.campfire().tuneTitle().equals(first[0])) next[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(next[0], "The second tune never began: " + trace[0]);
            h.assertTrue(moved[0] < .15, "Moved " + moved[0] + " from his seat between tunes: " + trace[0]);
        });
    }

    /**
     * Asked again while he plays («сыграй грустное», «повеселее»): the tune changes to that kind at once, starts over, and he stays on
     * his seat. The built-in set has both kinds, and each answer names the recording that starts.
     */
    @GameTest(template = "empty", batch = "campfire_again", timeoutTicks = 900)
    public static void askingAgainChangesTheTuneNotTheSeat(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "happiest", 1).success(), "Not taken");
        net.minecraft.world.phys.Vec3[] seat = {null};
        int[] stage = {0};
        long[] askedAt = {0};
        String[] sadTitle = {null};
        h.onEachTick(() -> {
            if (stage[0] == 0 && c.campfirePose() == CompanionCampfire.PLAYING) {
                h.assertTrue(tune(c).mood() >= 500, "Asked for the happiest one, got «" + c.campfire().tuneTitle() + "»");
                seat[0] = c.position();
                String before = c.campfire().tuneTitle();
                int starts = c.campfireTuneStart();
                var again = CompanionEvents.executeAction(player, "campfire_song", "saddest", 1);
                h.assertTrue(again.success() && c.campfire().active(), "Asking again: " + again.message());
                h.assertTrue("Самая грустная — 150 Recuerdos.".equals(again.message()), "Not the kind asked for: " + again.message());
                h.assertTrue(!c.campfire().tuneTitle().equals(before) && tune(c).mood() < 500,
                        "Not a sad tune at once: «" + c.campfire().tuneTitle() + "»");
                h.assertTrue(c.campfireTuneStart() == starts + 1 && c.campfire().playedTicks() <= 2,
                        "Not started over: start " + c.campfireTuneStart() + ", played " + c.campfire().playedTicks());
                sadTitle[0] = c.campfire().tuneTitle();
                askedAt[0] = h.getTick();
                stage[0] = 1;
            } else if (stage[0] == 1 && c.campfire().playedTicks() > 20) {
                int starts = c.campfireTuneStart();
                var again = CompanionEvents.executeAction(player, "campfire_song", "happiest", 1);
                h.assertTrue(again.success() && "Самая весёлая — 850 Gavotte.".equals(again.message()), "Not the kind asked for: " + again.message());
                h.assertTrue(tune(c).mood() >= 500 && !c.campfire().tuneTitle().equals(sadTitle[0]),
                        "Not a cheerful tune at once: «" + c.campfire().tuneTitle() + "»");
                h.assertTrue(c.campfireTuneStart() == starts + 1 && c.campfire().playedTicks() <= 2,
                        "Not started over: start " + c.campfireTuneStart() + ", played " + c.campfire().playedTicks());
                askedAt[0] = h.getTick();
                stage[0] = 2;
            }
            if (stage[0] >= 1) h.assertTrue(c.position().distanceTo(seat[0]) < .15 && c.campfirePose() == CompanionCampfire.PLAYING,
                    "Left his seat or stopped after being asked again: " + c.position() + " pose " + c.campfirePose());
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 2 && h.getTick() - askedAt[0] > 60, "Not played on after being asked again"));
    }

    /**
     * «Сыграй из майнкрафта» is asked for the evening: while the player's folder has a guitar recording, the disc that has played
     * out is followed by a disc again, not by a silent return to the guitar. The longest disc is 3860 ticks and the rest after it at
     * most 140.
     */
    @GameTest(template = "empty", batch = "campfire_discs", timeoutTicks = 4600)
    public static void theDiscsGoOnAfterAskingForMinecraftMusic(GameTestHelper h) throws java.io.IOException {
        ground(h);
        CompanionMusicLibrary.readFrom(oneSongFolder()); // the batch's @AfterBatch reads the player's folder again
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "vanilla", 1).success(), "Not taken");
        int[] firstStart = {-1};
        h.onEachTick(() -> {
            if (firstStart[0] >= 0 || c.campfirePose() != CompanionCampfire.PLAYING) return;
            h.assertTrue(c.campfireTune().startsWith("minecraft:music_disc."), "Not a disc to begin with: " + c.campfireTune());
            firstStart[0] = c.campfireTuneStart();
        });
        h.succeedWhen(() -> {
            h.assertTrue(firstStart[0] >= 0 && c.campfireTuneStart() > firstStart[0],
                    "The disc has not played out yet: start " + c.campfireTuneStart() + ", played " + c.campfire().playedTicks());
            h.assertTrue(c.campfireTune().startsWith("minecraft:music_disc."), "The evening went back to the guitar: " + c.campfireTune());
        });
    }

    /**
     * Another kind asked for while a disc plays ends the discs: «другую» starts the guitar recording, and when it has played out the
     * evening goes on with the guitar, not back to the discs. The recording is 30 s, 600 ticks.
     */
    @GameTest(template = "empty", batch = "campfire_discs_end", timeoutTicks = 1400)
    public static void anotherKindAskedWhileADiscPlaysEndsTheDiscs(GameTestHelper h) throws java.io.IOException {
        ground(h);
        CompanionMusicLibrary.readFrom(oneSongFolder()); // the batch's @AfterBatch reads the player's folder again
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "vanilla", 1).success(), "Not taken");
        int[] guitarStart = {-1};
        h.onEachTick(() -> {
            if (guitarStart[0] >= 0 || c.campfirePose() != CompanionCampfire.PLAYING) return;
            h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "next", 1).success(), "«Другую» not taken");
            h.assertTrue(c.campfireTune().startsWith("aicompanion:guitar_folder/"), "«Другую» is not the guitar: " + c.campfireTune());
            guitarStart[0] = c.campfireTuneStart();
        });
        h.succeedWhen(() -> {
            h.assertTrue(guitarStart[0] >= 0 && c.campfireTuneStart() > guitarStart[0],
                    "The guitar has not played out yet: start " + c.campfireTuneStart() + ", played " + c.campfire().playedTicks());
            h.assertTrue(c.campfireTune().startsWith("aicompanion:guitar_folder/"), "The evening went back to the discs: " + c.campfireTune());
        });
    }

    /** /sit: the player sits on the block he stands on; /sit again stands him up, and the seat is gone. Nothing of it is saved. */
    @GameTest(template = "empty", batch = "campfire_sit")
    public static void sitCommandSeatsThePlayerAndLetsHimUp(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 20, 20, 10, 10);
        ServerPlayer player = owner(h, c);
        var commands = h.getLevel().getServer().getCommands();
        var feet = player.position();
        // A mock player does not run the physics that would set it after the teleport.
        player.setOnGround(true);
        commands.performPrefixedCommand(player.createCommandSourceStack(), "sit");
        h.assertTrue(player.getVehicle() instanceof dev.aicompanion.entity.CompanionSeat, "Not seated: " + player.getVehicle());
        var seat = player.getVehicle();
        h.assertTrue(seat.position().distanceTo(feet) < .01 && !seat.shouldBeSaved(), "The seat is not at his feet or would be saved");
        h.runAtTickTime(h.getTick() + 10, () -> {
            h.assertTrue(player.getVehicle() == seat && seat.isAlive(), "Seat lost while he sits");
            commands.performPrefixedCommand(player.createCommandSourceStack(), "sit");
            h.assertTrue(!player.isPassenger(), "Still seated after /sit again");
        });
        h.runAtTickTime(h.getTick() + 15, () -> h.succeedIf(() -> h.assertTrue(seat.isRemoved(), "The empty seat stayed in the world")));
    }

    /** No fire near, a campfire in his bag: he sets that one down (a real block from the bag) and plays by it. */
    @GameTest(template = "empty", batch = "campfire_bag", timeoutTicks = 600)
    public static void setsDownHisOwnCampfireFromTheBag(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 16, 16, 13, 16);
        c.setItem(0, new ItemStack(Items.CAMPFIRE, 2));
        var result = CompanionEvents.executeAction(owner(h, c), "campfire_song", "", 1);
        h.assertTrue(result.success(), "Refused: " + result.message());
        h.assertTrue(campfires(h) == 1 && count(c, Items.CAMPFIRE) == 1, "Not one campfire set down from the bag: " + campfires(h) + " placed, " + count(c, Items.CAMPFIRE) + " left");
        h.assertTrue(c.campfire().fire() != null && CampfireBlock.isLitCampfire(h.getLevel().getBlockState(c.campfire().fire())), "The evening is not by the new fire");
        h.succeedWhen(() -> h.assertTrue(c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().tunesStarted() > 0,
                "Not playing by his fire: pose " + c.campfirePose() + ", ended " + c.campfire().ended()));
    }

    /**
     * Neither a fire near nor one in the bag: a fire is not needed for the music (owner 09.11). He sits down beside the player, facing
     * him, and plays; nothing is placed and nothing taken from the bag. The player walking off ends it.
     */
    @GameTest(template = "empty", batch = "campfire_none", timeoutTicks = 600)
    public static void withoutAFireHeSitsDownBesideThePlayer(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 20, 16, 13, 16);
        ServerPlayer player = owner(h, c);
        c.setItem(0, new ItemStack(Items.OAK_LOG, 3));
        var result = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(result.success() && c.campfire().active() && c.campfire().fire() == null, "Not taken without a fire: " + result.message());
        boolean[] left = {false};
        h.onEachTick(() -> {
            if (left[0] || c.campfirePose() != CompanionCampfire.PLAYING || c.campfire().playedTicks() < 20) return;
            h.assertTrue(c.distanceToSqr(player) <= 3 * 3 && c.distanceToSqr(player) >= 1, "Not sitting beside the player: " + Math.sqrt(c.distanceToSqr(player)));
            h.assertTrue(h.getTick() < 20 * 12, "Took " + h.getTick() + " ticks to sit down and play");
            float toPlayer = (float) (net.minecraft.util.Mth.atan2(player.getZ() - c.getZ(), player.getX() - c.getX()) * net.minecraft.util.Mth.RAD_TO_DEG) - 90F;
            h.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(c.yBodyRot - toPlayer)) < 15, "Not facing the player: body " + c.yBodyRot + ", player at " + toPlayer);
            h.assertTrue(campfires(h) == 0 && count(c, Items.OAK_LOG) == 3, "Something was placed or spent");
            var away = h.absoluteVec(new net.minecraft.world.phys.Vec3(28.5, GROUND + 1, 28.5));
            player.teleportTo(away.x, away.y, away.z);
            left[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(left[0], "Never sat down and played: pose " + c.campfirePose() + ", ended " + c.campfire().ended());
            h.assertTrue(!c.campfire().active() && c.campfirePose() == CompanionCampfire.STANDING && "player_left".equals(c.campfire().ended()),
                    "Still playing after the player left: " + c.campfire().ended());
        });
    }

    /**
     * While the song sounds his head goes from the guitar to the player, the fire and a cow close by and back, a few degrees a
     * tick, the body still facing where he sat down; when the song is over he looks at the player.
     */
    @GameTest(template = "empty", batch = "campfire_gaze", timeoutTicks = 1400)
    public static void looksAroundWhileHePlaysAndAtThePlayerAfter(GameTestHelper h) {
        gazeGround(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        var cow = h.spawn(EntityType.COW, 16, GROUND + 1, 18);
        cow.setNoAi(true);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "", 1).success(), "Refused");
        var fire = net.minecraft.world.phys.Vec3.atBottomCenterOf(h.absolutePos(FIRE));
        float[] last = new float[3];
        boolean[] seen = new boolean[5];
        int[] ticks = {0, 0};
        h.onEachTick(() -> {
            if (c.campfirePose() == CompanionCampfire.STANDING || c.campfire().tunesStarted() == 0) { ticks[0] = 0; return; }
            float head = c.getYHeadRot(), pitch = c.getXRot(), body = c.getYRot();
            if (ticks[0]++ > 0) {
                h.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(head - last[0])) <= 6.5F, "Head jerked: " + last[0] + " to " + head);
                h.assertTrue(Math.abs(pitch - last[1]) <= 3.5F, "Head nodded sharply: " + last[1] + " to " + pitch);
                h.assertTrue(body == last[2] && Math.abs(net.minecraft.util.Mth.wrapDegrees(c.yBodyRot - body)) < 1, "The body turned");
            }
            last[0] = head; last[1] = pitch; last[2] = body;
            // Once he has sat down the player steps aside of the fire, so that a look at one is not a look at the other.
            if (ticks[0] == 1 && c.campfire().tunesStarted() == 1) {
                var aside = c.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, body + 40).scale(3));
                player.teleportTo(aside.x, aside.y, aside.z);
            }
            boolean resting = c.campfireTune().isEmpty();
            if (!resting) {
                if (heading(c, player.position()) < 6) seen[0] = true;
                if (heading(c, fire) < 6) seen[1] = true;
                if (heading(c, cow.position()) < 6) seen[2] = true;
                // The guitar look: down, and turned to the neck on his left. Not told by the fire: he may have slid a few degrees since sitting.
                if (pitch > 37 && Math.abs(net.minecraft.util.Mth.wrapDegrees(head - body) + 8) < 1) seen[3] = true;
            } else if (++ticks[1] > 30 && heading(c, player.position()) < 6) seen[4] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(seen[0] && seen[1] && seen[2] && seen[3], "While playing, seen player/fire/cow/guitar: " + java.util.Arrays.toString(seen));
            h.assertTrue(seen[4], "Did not look at the player after the song: " + ticks[1]);
            cow.discard();
        });
    }

    /**
     * A story due by the fire: not over a song; in the pause after it the next song waits until the story is told (without the
     * wait the pause is 140 ticks at most, and the song would begin over his words).
     */
    @GameTest(template = "empty", batch = "campfire_gaze", timeoutTicks = 1600)
    public static void theNextSongWaitsForAStoryToldInThePause(GameTestHelper h) {
        gazeGround(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(c.campfire().holdForStory(""), "No evening, yet the story is held back");
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "", 1).success(), "Refused");
        String story = "а".repeat(200);
        long[] toldAt = {-1}, nextAt = {-1};
        boolean[] refused = {false};
        h.onEachTick(() -> {
            if (nextAt[0] < 0 && c.campfire().tunesStarted() == 2) nextAt[0] = h.getTick();
            if (c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().tunesStarted() == 1) {
                h.assertTrue(!c.campfire().holdForStory(""), "A story over the song");
                refused[0] = true;
            }
            if (toldAt[0] >= 0 && nextAt[0] < 0 && h.getTick() - toldAt[0] > 30) {
                h.assertTrue(heading(c, player.position()) < 6 && c.getXRot() < 37, "Looked away in the middle of the story: " + heading(c, player.position()));
            }
            if (toldAt[0] < 0 && refused[0] && c.campfireTune().isEmpty()) {
                h.assertTrue(c.campfire().holdForStory(""), "No story in the pause");
                c.campfire().holdForStory(story);
                toldAt[0] = h.getTick();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(toldAt[0] >= 0 && nextAt[0] >= 0, "Tunes " + c.campfire().tunesStarted() + ", told " + toldAt[0]);
            h.assertTrue(nextAt[0] - toldAt[0] >= 430, "The song began over the story: " + (nextAt[0] - toldAt[0]));
        });
    }

    /** A story that is due but never picked (an empty bank) holds the pause once, not for good. */
    @GameTest(template = "empty", batch = "campfire_gaze", timeoutTicks = 1600)
    public static void aStoryNeverPickedDoesNotStallTheSongs(GameTestHelper h) {
        gazeGround(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "campfire_song", "", 1).success(), "Refused");
        long[] restedAt = {-1};
        h.onEachTick(() -> {
            if (c.campfire().tunesStarted() != 1 || !c.campfireTune().isEmpty()) return;
            if (restedAt[0] < 0) restedAt[0] = h.getTick();
            h.assertTrue(h.getTick() - restedAt[0] < 220, "The pause never ends");
            if (h.getTick() % 20 == 0) c.campfire().holdForStory("");
        });
        h.succeedWhen(() -> h.assertTrue(c.campfire().tunesStarted() == 2, "Tunes " + c.campfire().tunesStarted()));
    }

    /** «Живые повадки» off: his eyes stay on the fire while he plays. An offended companion never looks at the player. */
    @GameTest(template = "empty", batch = "campfire_gaze", timeoutTicks = 900)
    public static void theHeadStaysOnTheFireWithTheHabitsOff(GameTestHelper h) {
        gazeGround(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        dev.aicompanion.entity.CompanionAttention.setOn(c, false);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "", 1).success(), "Refused");
        var fire = net.minecraft.world.phys.Vec3.atBottomCenterOf(h.absolutePos(FIRE));
        int[] played = {0};
        h.onEachTick(() -> {
            if (c.campfirePose() != CompanionCampfire.PLAYING) return;
            h.assertTrue(heading(c, fire) < 8, "The eyes left the fire with the habits off: " + heading(c, fire));
            played[0]++;
        });
        h.succeedWhen(() -> h.assertTrue(played[0] > 300, "Played " + played[0]));
    }

    @GameTest(template = "empty", batch = "campfire_gaze", timeoutTicks = 900)
    public static void anOffendedOneNeverLooksAtThePlayerOverTheGuitar(GameTestHelper h) {
        gazeGround(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        var bonds = dev.aicompanion.entity.CompanionBonds.get(h.getLevel().getServer());
        // Offended as of today: an offence of days ago has faded by now in a long run, and he looked at the player (CI, 29.12).
        long today = Math.max(1, dev.aicompanion.entity.CompanionBond.dayOf(h.getLevel().getGameTime()));
        for (long day = today - 1; day <= today; day++)
            for (int i = 0; i < 2; i++) bonds.hitByPlayer(player.getUUID(), day, day * 10_000L + i * 700L, false);
        h.assertTrue(!c.gazeMeetsEyes(), "The bond did not fall: " + c.gazeBondScore());
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "", 1).success(), "Refused");
        int[] played = {0};
        boolean[] guitar = {false};
        h.onEachTick(() -> {
            // The world remembers 64 owners, the last seen ones: among many scenes at once this one's offence was dropped (review of #687).
            bonds.markSeen(player.getUUID(), System.currentTimeMillis() + 3_600_000L);
            if (c.campfirePose() != CompanionCampfire.PLAYING) return;
            h.assertTrue(!c.gazeMeetsEyes(), "Test setup: the offence is gone, score " + c.gazeBondScore() + ", owners " + bonds.ownerCount());
            // The fire stands between them: only a look raised to the player's face would be level.
            h.assertTrue(c.getXRot() > 5, "Looked up at the player while offended: " + c.getXRot());
            guitar[0] |= c.getXRot() > 37;
            played[0]++;
        });
        h.succeedWhen(() -> h.assertTrue(played[0] > 300 && guitar[0], "Played " + played[0]));
    }

    /** How far, in degrees, his head is turned from a place. */
    private static float heading(CompanionEntity c, net.minecraft.world.phys.Vec3 at) {
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(c.getYHeadRot() - dev.aicompanion.entity.CompanionGaze.yawTo(c.getX(), c.getZ(), at.x, at.z)));
    }

    /**
     * The player stays by a lit fire for half a minute: he sits down and plays on his own; the player walks off and the evening ends.
     * Not again by itself while the player stays, after he was stopped.
     */
    @GameTest(template = "empty", batch = "campfire_linger", timeoutTicks = 1400)
    public static void playsOnHisOwnWhenThePlayerLingersByTheFire(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 11, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        c.setLifestyle(c.loadsChunks(), false);
        long[] startedAt = {-1};
        boolean[] left = {false};
        h.onEachTick(() -> {
            if (startedAt[0] < 0 && c.campfire().active()) startedAt[0] = h.getTick();
            if (!left[0] && c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().playedTicks() > 20) {
                var away = h.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, GROUND + 1, 2.5));
                player.teleportTo(away.x, away.y, away.z);
                left[0] = true;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(startedAt[0] >= 20L * 25, "Began before the player had lingered: tick " + startedAt[0]);
            h.assertTrue(left[0], "Did not sit down and play by himself: pose " + c.campfirePose());
            h.assertTrue(!c.campfire().active() && c.campfirePose() == CompanionCampfire.STANDING, "Still playing after the player left");
        });
    }

    /**
     * «Сыграй» on a slope with grass and leaves and no fire: he sits down beside the player and plays, as the owner asked (issue
     * #267, stream 29.11: «Сяду рядом и сыграю.»). The player stands on a grass slope with a leaf canopy over it, the companion
     * below him: the evening must really start — PLAYING and a tune synced — within fifteen seconds, not merely become active().
     * A flat arena cannot reproduce the owner's long silence (the slope start measured 6.2 s here; the route search runs
     * apart from the ticks, so a slow host takes more of them), so this test guards the
     * reported scene rather than a particular approach fix.
     */
    @GameTest(template = "empty", batch = "campfire_slope", timeoutTicks = 600)
    public static void playsWithoutAFireOnASlopeWithGrassAndLeaves(GameTestHelper h) {
        playOnSlope(h, false);
    }

    @GameTest(template = "empty", batch = "campfire_passing", timeoutTicks = 400)
    public static void aCalmEndermanDoesNotInterruptTheWalkToTheSeat(GameTestHelper h) {
        playOnSlope(h, true);
    }

    @GameTest(template = "empty", batch = "campfire_calm", timeoutTicks = 300)
    public static void onlyAnAngryEndermanStopsTheMusic(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        var enderman = h.spawn(EntityType.ENDERMAN, 14, GROUND + 1, 26);
        enderman.setNoAi(true);
        var result = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(result.success() && c.campfire().active(), "Refused beside a calm enderman: " + result.message());
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(c.campfirePose() == CompanionCampfire.PLAYING, "No music beside a calm enderman");
        }).thenExecute(() -> enderman.setPersistentAngerTarget(player.getUUID())).thenWaitUntil(() -> {
            h.assertTrue(!c.campfire().active() && "danger".equals(c.campfire().ended()), "Kept playing beside an angry enderman");
        }).thenSucceed();
    }

    private static void playOnSlope(GameTestHelper h, boolean passingEnderman) {
        ground(h);
        // A grass slope rising east, with a leaf canopy over it: the slope of the stream, no fire.
        for (int x = 10; x <= 20; x++) {
            int top = GROUND + 1 + (x - 10) / 2;
            for (int z = 13; z <= 19; z++) for (int y = GROUND + 1; y <= top; y++) h.setBlock(new BlockPos(x, y, z), Blocks.GRASS_BLOCK);
        }
        for (int x = 12; x <= 20; x += 2) for (int z = 14; z <= 18; z += 2)
            h.setBlock(new BlockPos(x, GROUND + 2 + (x - 10) / 2, z), Blocks.OAK_LEAVES);
        CompanionEntity c = spawn(h, 8, 16, 20, 16);
        ServerPlayer player = owner(h, c);
        var top = h.absoluteVec(new net.minecraft.world.phys.Vec3(20.5, GROUND + 7, 16.5));
        player.teleportTo(top.x, top.y, top.z);
        var result = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(result.success() && c.campfire().active() && c.campfire().fire() == null,
                "Not taken without a fire: " + result.message());
        if (passingEnderman) h.spawn(EntityType.ENDERMAN, 20, GROUND + 1, 25).setNoAi(true);
        StringBuilder trace = new StringBuilder();
        int[] lastPose = {-1};
        h.onEachTick(() -> {
            int pose = c.campfirePose();
            if (pose != lastPose[0]) { trace.append(h.getTick()).append(':').append(pose).append(' '); lastPose[0] = pose; }
        });
        h.succeedWhen(() -> {
            h.assertTrue(c.campfire().active(), "The evening ended: " + c.campfire().ended() + " " + trace);
            h.assertTrue(c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().tunesStarted() > 0,
                    "Never played: pose " + c.campfirePose() + ", ended " + c.campfire().ended() + " " + trace);
            h.assertTrue(h.getTick() < 20 * 15, "Took " + h.getTick() + " ticks to start playing on the slope: " + trace);
            h.assertTrue(c.campfireTune().startsWith("aicompanion:guitar_builtin/"), "No tune synced: " + c.campfireTune());
        });
    }

    /**
     * A zombie by the fire that is after nobody (issue #267, item 3): the first «сыграй» plays with a word about it, it does not end
     * the evening, and a blow on the player still does.
     */
    @GameTest(template = "empty", batch = "campfire_monster", timeoutTicks = 900)
    public static void aZombieOnlyStandingNearDoesNotRefuseAndABlowStillEndsIt(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        var zombie = h.spawn(EntityType.ZOMBIE, 16, GROUND + 1, 27);
        zombie.setNoAi(true);
        // Shade over the zombie so it does not burn in daylight while the evening goes on.
        h.setBlock(new BlockPos(16, GROUND + 3, 27), Blocks.OAK_LEAVES);
        ServerPlayer player = owner(h, c);
        var asked = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(asked.success() && c.campfire().active(), "Refused with a zombie only standing near: " + asked.message());
        h.assertTrue(asked.message().contains("Монстры рядом"), "Not a word about the monsters: " + asked.message());
        boolean[] playing = {false};
        h.onEachTick(() -> {
            if (playing[0] || c.campfirePose() != CompanionCampfire.PLAYING || c.campfire().playedTicks() < 40) return;
            playing[0] = true;
            h.assertTrue(c.campfire().active(), "The zombie near ended the evening: " + c.campfire().ended());
            h.assertTrue(zombie.isAlive() && zombie.distanceToSqr(c) <= 12 * 12, "The zombie is no longer near: " + zombie.position());
            h.assertTrue(c.getTarget() == null, "He went for the zombie: " + c.getTarget());
            player.setLastHurtByMob(zombie); // a blow on the player still comes first
        });
        h.succeedWhen(() -> {
            h.assertTrue(playing[0], "Never played on insistence: pose " + c.campfirePose() + ", ended " + c.campfire().ended());
            h.assertTrue(!c.campfire().active() && "danger".equals(c.campfire().ended()) && c.campfirePose() == CompanionCampfire.STANDING,
                    "Played on after the blow: active " + c.campfire().active() + ", ended " + c.campfire().ended());
            zombie.discard();
        });
    }

    /**
     * A monster already after the player and seeing him: the first «сыграй» is refused, asking again within a minute is not
     * (the insistence of #322; whether he then gets up to fight it off is his guard's business).
     */
    @GameTest(template = "empty", batch = "campfire_monster")
    public static void askingAgainPlaysThoughAMonsterIsAfterThePlayer(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        var husk = h.spawn(EntityType.HUSK, 16, GROUND + 1, 27);
        husk.setNoAi(true);
        ServerPlayer player = owner(h, c);
        husk.setTarget(player);
        h.assertTrue(husk.hasLineOfSight(player), "The scene: the monster does not see the player");
        var refused = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(!refused.success() && !c.campfire().active(), "Not refused with a monster after the player: " + refused.message());
        var insisted = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(insisted.success() && c.campfire().active(), "Asked again, still refused: " + insisted.message());
        husk.discard();
        h.succeed();
    }

    /** A monster after the player behind a wall cannot get at him: the first request plays. */
    @GameTest(template = "empty", batch = "campfire_monster")
    public static void aMonsterBehindAWallDoesNotRefuseTheRequest(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        for (int x = 1; x <= 30; x++) for (int y = 1; y <= 6; y++) h.setBlock(new BlockPos(x, GROUND + y, 22), Blocks.STONE);
        var husk = h.spawn(EntityType.HUSK, 14, GROUND + 1, 24);
        husk.setNoAi(true);
        ServerPlayer player = owner(h, c);
        husk.setTarget(player);
        var asked = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(asked.success() && c.campfire().active(), "Refused for a monster behind a wall: " + asked.message());
        husk.discard();
        h.succeed();
    }

    /** A creeper behind a wall, however near, neither refuses the request nor ends the evening. */
    @GameTest(template = "empty", batch = "campfire_monster", timeoutTicks = 600)
    public static void aCreeperBehindAWallDoesNotKeepTheGuitarAway(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        for (int x = 1; x <= 30; x++) for (int y = 1; y <= 6; y++) h.setBlock(new BlockPos(x, GROUND + y, 20), Blocks.STONE);
        var creeper = h.spawn(EntityType.CREEPER, 14, GROUND + 1, 21);
        creeper.setNoAi(true);
        ServerPlayer player = owner(h, c);
        var asked = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(asked.success() && c.campfire().active(), "Refused for a creeper behind a wall: " + asked.message());
        h.succeedWhen(() -> {
            h.assertTrue(c.campfire().active(), "The creeper behind the wall ended it: " + c.campfire().ended());
            h.assertTrue(c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().playedTicks() >= 40, "Not playing yet");
            creeper.discard();
        });
    }

    /** A creeper close by is refused however often he is asked; one that comes up during such an evening ends it. */
    @GameTest(template = "empty", batch = "campfire_monster", timeoutTicks = 600)
    public static void aCreeperCloseByStillKeepsTheGuitarAway(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        var creeper = h.spawn(EntityType.CREEPER, 14, GROUND + 1, 21);
        creeper.setNoAi(true);
        ServerPlayer player = owner(h, c);
        for (int i = 0; i < 2; i++) {
            var result = CompanionEvents.executeAction(player, "campfire_song", "", 1);
            h.assertTrue(!result.success() && !c.campfire().active(), "Played with a creeper close by: " + result.message());
        }
        var far = h.absoluteVec(new net.minecraft.world.phys.Vec3(14.5, GROUND + 1, 27.5));
        creeper.teleportTo(far.x, far.y, far.z);
        var asked = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(asked.success() && c.campfire().active(), "Refused with the creeper far off: " + asked.message());
        boolean[] came = {false};
        h.onEachTick(() -> {
            if (came[0] || c.campfirePose() != CompanionCampfire.PLAYING) return;
            came[0] = true;
            var close = h.absoluteVec(new net.minecraft.world.phys.Vec3(14.5, GROUND + 1, 21.5));
            creeper.teleportTo(close.x, close.y, close.z);
        });
        h.succeedWhen(() -> {
            h.assertTrue(came[0] && !c.campfire().active() && "danger".equals(c.campfire().ended()),
                    "Played on with a creeper close: " + came[0] + " " + c.campfire().ended());
            creeper.discard();
        });
    }

    /** The evening began in peace and the player walked off nine blocks: a creeper by the player, far from the fire and from him, ends it. */
    @GameTest(template = "empty", batch = "campfire_monster", timeoutTicks = 600)
    public static void aCreeperByThePlayerEndsAPeacefulEvening(GameTestHelper h) { creeperByThePlayer(h, false); }

    /** The same creeper behind a wall cannot get at the player: he plays on. */
    @GameTest(template = "empty", batch = "campfire_monster", timeoutTicks = 600)
    public static void aCreeperBehindAWallByThePlayerLeavesAPeacefulEvening(GameTestHelper h) { creeperByThePlayer(h, true); }

    private static void creeperByThePlayer(GameTestHelper h, boolean wall) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        if (wall) for (int x = 1; x <= 30; x++) for (int y = 1; y <= 6; y++) h.setBlock(new BlockPos(x, GROUND + y, FIRE.getZ() + 11), Blocks.STONE);
        ServerPlayer player = owner(h, c);
        var asked = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(asked.success() && c.campfire().active() && !asked.message().contains("Монстры"), "Not a peaceful start: " + asked.message());
        long[] came = {-1};
        net.minecraft.world.entity.monster.Creeper[] creeper = {null};
        h.onEachTick(() -> {
            if (came[0] >= 0 || c.campfirePose() != CompanionCampfire.PLAYING) return;
            came[0] = h.getTick();
            var off = h.absoluteVec(new net.minecraft.world.phys.Vec3(FIRE.getX() + .5, GROUND + 1, FIRE.getZ() + 9.5));
            player.teleportTo(off.x, off.y, off.z);
            creeper[0] = h.spawn(EntityType.CREEPER, FIRE.getX(), GROUND + 1, FIRE.getZ() + 14);
            creeper[0].setNoAi(true);
            h.assertTrue(creeper[0].distanceTo(c) > 12 && creeper[0].distanceToSqr(h.absolutePos(FIRE).getCenter()) > 12 * 12, "Test setup: the creeper is by the fire");
        });
        h.succeedWhen(() -> {
            h.assertTrue(came[0] >= 0 && h.getTick() - came[0] >= 40, "Not there yet");
            if (wall) h.assertTrue(c.campfire().active(), "The creeper behind the wall ended it: " + c.campfire().ended());
            else h.assertTrue(!c.campfire().active() && "danger".equals(c.campfire().ended()), "Played on with a creeper by the player: " + c.campfire().ended());
            creeper[0].discard();
        });
    }

    /** By himself he never begins with a monster near, however long the player stays by the fire. */
    @GameTest(template = "empty", batch = "campfire_monster", timeoutTicks = 900)
    public static void byHimselfHeStillNeverBeginsNearMonsters(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 11, 16, 14, 16);
        c.setLifestyle(c.loadsChunks(), false);
        var husk = h.spawn(EntityType.HUSK, 16, GROUND + 1, 27);
        husk.setNoAi(true);
        h.onEachTick(() -> h.assertTrue(!c.campfire().active(), "Began by himself with a monster near"));
        h.runAtTickTime(LINGER + 200, () -> { husk.discard(); h.succeed(); });
    }

    /** The switch «Гитара по настоянию» off: asked again within the minute, he still refuses while the monster stands near. */
    @GameTest(template = "empty", batch = "campfire_monster", timeoutTicks = 200)
    public static void withTheInsistSwitchOffAskingAgainIsRefusedToo(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        c.campfire().setPlaysOnInsist(false);
        var husk = h.spawn(EntityType.HUSK, 16, GROUND + 1, 27);
        husk.setNoAi(true);
        ServerPlayer player = owner(h, c);
        var refused = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(!refused.success() && !c.campfire().active(), "Not refused with a monster by the fire: " + refused.message());
        var again = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(!again.success() && !c.campfire().active(), "Played on insistence with the switch off: " + again.message());
        husk.discard();
        h.succeed();
    }

    /** The switch turned off while he plays on insistence: the monster still near ends the evening, as without insistence. */
    @GameTest(template = "empty", batch = "campfire_monster", timeoutTicks = 600)
    public static void theInsistSwitchTurnedOffEndsTheInsistedEvening(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        var husk = h.spawn(EntityType.HUSK, 16, GROUND + 1, 27);
        husk.setNoAi(true);
        ServerPlayer player = owner(h, c);
        CompanionEvents.executeAction(player, "campfire_song", "", 1);
        var insisted = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(insisted.success() && c.campfire().active(), "Asked again, still refused: " + insisted.message());
        boolean[] off = {false};
        h.onEachTick(() -> {
            if (off[0] || c.campfirePose() != CompanionCampfire.PLAYING) return;
            off[0] = true;
            c.campfire().setPlaysOnInsist(false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(off[0], "Never sat down and played: pose " + c.campfirePose() + ", ended " + c.campfire().ended());
            h.assertTrue(!c.campfire().active() && "danger".equals(c.campfire().ended()),
                    "Played on with the switch off: active " + c.campfire().active() + ", ended " + c.campfire().ended());
            husk.discard();
        });
    }

    /**
     * Playing on the player's insistence, a blow on the player still comes first: the guitar goes away. A phantom: without a bow
     * he does not take it on, so nothing but the blow itself can end the music.
     */
    @GameTest(template = "empty", batch = "campfire_monster", timeoutTicks = 600)
    public static void aBlowOnThePlayerEndsTheInsistedEvening(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 12, 16, 14, 16);
        var phantom = h.spawn(EntityType.PHANTOM, 16, GROUND + 1, 27);
        phantom.setNoAi(true);
        ServerPlayer player = owner(h, c);
        CompanionEvents.executeAction(player, "campfire_song", "", 1);
        var insisted = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(insisted.success() && c.campfire().active(), "Asked again, still refused: " + insisted.message());
        boolean[] hit = {false};
        h.onEachTick(() -> {
            if (hit[0] || c.campfirePose() != CompanionCampfire.PLAYING) return;
            hit[0] = true;
            player.setLastHurtByMob(phantom); // what the phantom's bite records on the player
        });
        h.succeedWhen(() -> {
            h.assertTrue(hit[0], "Never sat down and played: pose " + c.campfirePose() + ", ended " + c.campfire().ended());
            h.assertTrue(!c.campfire().active() && "danger".equals(c.campfire().ended()) && c.campfirePose() == CompanionCampfire.STANDING,
                    "Played on after the blow: active " + c.campfire().active() + ", ended " + c.campfire().ended());
            phantom.discard();
        });
    }

    /**
     * «Олег играет у костра» off (the player's switch in «Поведение»): «сыграй» says so and no guitar comes out; the player lingers by
     * a lit fire and no evening begins by itself.
     */
    @GameTest(template = "empty", batch = "campfire_off", timeoutTicks = 900)
    public static void switchedOffThereIsNoGuitarByTheFire(GameTestHelper h) {
        ground(h);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 11, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        c.setLifestyle(c.loadsChunks(), false);
        c.setPlaysByTheFire(false);
        var result = CompanionEvents.executeAction(player, "campfire_song", "", 1);
        h.assertTrue(!result.success() && !c.campfire().active(), "The guitar came out with the switch off: " + result.message());
        h.assertTrue(result.message().contains("выключено"), "Not said plainly: " + result.message());
        boolean[] began = {false};
        h.onEachTick(() -> { if (c.campfire().active()) began[0] = true; });
        h.runAtTickTime(h.getTick() + 700, () -> {
            h.assertTrue(!began[0] && c.campfirePose() == CompanionCampfire.STANDING,
                    "An evening began by itself with the switch off: pose " + c.campfirePose());
            h.succeed();
        });
    }

    /** The switch lives in the save with him; an old save has it on, as the guitar had before the switch existed. */
    @GameTest(template = "empty")
    public static void theFireSwitchIsSavedAndAnOldSaveHasItOn(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 4, 1, 4);
        h.assertTrue(c.playsByTheFire(), "The switch is not on by default");
        c.setPlaysByTheFire(false);
        CompanionEntity other = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        other.load(c.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
        h.assertTrue(!other.playsByTheFire(), "The switch was not saved");
        CompanionEntity third = h.spawn(AICompanionMod.COMPANION.get(), 12, 1, 12);
        third.setPlaysByTheFire(false);
        third.load(new net.minecraft.nbt.CompoundTag());
        h.assertTrue(third.playsByTheFire(), "An old save loaded with the switch off");
        h.succeed();
    }
}
