package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAttention;
import dev.aicompanion.entity.CompanionBonds;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** «Живые повадки»: a free companion turns to a monster's voice and a blast, looks where the player looks and crouches with him. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAttentionTests {
    private CompanionAttentionTests() { }

    private record Scene(CompanionEntity oleg, ServerPlayer player) { }

    @GameTest(template = "empty", batch = "attention_sound", timeoutTicks = 300)
    public static void heTurnsToAMonstersVoiceAndNotAgainRightAway(GameTestHelper h) {
        CompanionEntity oleg = scene(h).oleg();
        Vec3 first = oleg.position().add(8, 1, 0), second = oleg.position().add(0, 1, 8);
        h.startSequence()
                .thenIdle(5).thenExecute(() -> voice(h, first, SoundSource.NEUTRAL))
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(!looksAt(oleg, first), "He turned to a sound that is no monster's");
                    voice(h, first, SoundSource.HOSTILE);
                })
                .thenIdle(3).thenExecute(() -> h.assertTrue(looksAt(oleg, first), "He did not turn to the monster's voice"))
                .thenIdle(40).thenExecute(() -> {
                    h.assertTrue(!looksAt(oleg, first), "Still on the sound after two seconds");
                    voice(h, second, SoundSource.HOSTILE);
                })
                .thenIdle(3).thenExecute(() -> h.assertTrue(!looksAt(oleg, second), "He turned again within eight seconds"))
                .thenIdle(130).thenExecute(() -> voice(h, second, SoundSource.HOSTILE))
                .thenIdle(3).thenExecute(() -> h.assertTrue(looksAt(oleg, second), "He did not turn once the pause was over"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "attention_blast", timeoutTicks = 100)
    public static void heTurnsToAnExplosion(GameTestHelper h) {
        CompanionEntity oleg = scene(h).oleg();
        Vec3 at = oleg.position().add(8, 1, 0);
        h.startSequence()
                .thenIdle(5).thenExecute(() -> h.getLevel().explode(null, at.x, at.y, at.z, 1.0F, Level.ExplosionInteraction.NONE))
                .thenIdle(3).thenExecute(() -> h.assertTrue(looksAt(oleg, at), "He did not turn to the explosion"))
                .thenSucceed();
    }

    /** A step is no voice and spends no pause; a blast does not wait for a voice's pause, only for another blast's. */
    @GameTest(template = "empty", batch = "attention_steps", timeoutTicks = 100)
    public static void aStepDrawsNoLookAndABlastDoesNotWaitForAVoice(GameTestHelper h) {
        CompanionEntity oleg = scene(h).oleg();
        Vec3 step = oleg.position().add(8, 1, 0), growl = oleg.position().add(0, 1, 8), blast = oleg.position().add(-8, 1, 0);
        h.startSequence()
                .thenIdle(5).thenExecute(() ->
                        h.getLevel().playSound(null, step.x, step.y, step.z, SoundEvents.ZOMBIE_STEP, SoundSource.HOSTILE, 0.15F, 1.0F))
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(!looksAt(oleg, step), "He turned to a monster's step");
                    voice(h, growl, SoundSource.HOSTILE);
                })
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(looksAt(oleg, growl), "The step spent the pause: no turn to the voice after it");
                    h.getLevel().explode(null, blast.x, blast.y, blast.z, 1.0F, Level.ExplosionInteraction.NONE);
                })
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(looksAt(oleg, blast), "The voice's pause kept him from the blast");
                    h.getLevel().explode(null, step.x, step.y, step.z, 1.0F, Level.ExplosionInteraction.NONE);
                })
                .thenIdle(3).thenExecute(() -> h.assertTrue(!looksAt(oleg, step), "He turned to a second blast within eight seconds"))
                .thenSucceed();
    }

    /** His bag open, the switch off, an offended bond: no turn. The refused sounds do not spend the pause either. */
    @GameTest(template = "empty", batch = "attention_not_now", timeoutTicks = 400)
    public static void busySwitchedOffOrOffendedHeDoesNotTurn(GameTestHelper h) {
        Scene s = scene(h);
        CompanionEntity oleg = s.oleg();
        Vec3 at = oleg.position().add(8, 1, 0);
        h.startSequence()
                .thenIdle(5).thenExecute(() -> { oleg.startOpen(s.player()); voice(h, at, SoundSource.HOSTILE); })
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(!looksAt(oleg, at), "He turned while busy");
                    oleg.stopOpen(s.player());
                    CompanionAttention.setOn(oleg, false);
                    voice(h, at, SoundSource.HOSTILE);
                })
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(!looksAt(oleg, at), "He turned with the habits switched off");
                    CompanionAttention.setOn(oleg, true);
                    voice(h, at, SoundSource.HOSTILE);
                })
                .thenIdle(3).thenExecute(() -> h.assertTrue(looksAt(oleg, at), "Free again, he did not turn"))
                .thenIdle(170).thenExecute(() -> { offend(h, s); voice(h, at, SoundSource.HOSTILE); })
                .thenIdle(3).thenExecute(() -> h.assertTrue(!looksAt(oleg, at), "An offended companion turned to the sound"))
                .thenSucceed();
    }

    /**
     * Eyes that keep moving, a player over eight blocks away and one behind a wall draw nothing. Held near him for two seconds, they
     * are followed for a few seconds, then left alone for ten.
     */
    @GameTest(template = "empty", batch = "attention_stare", timeoutTicks = 800)
    public static void heLooksWhereThePlayerHasBeenLooking(GameTestHelper h) {
        Scene s = scene(h);
        CompanionEntity oleg = s.oleg();
        ServerPlayer player = s.player();
        // Walls to look at from where the player stands: to the east of him, to the south, and south of the far spot.
        for (int y = 1; y <= 3; y++) {
            h.setBlock(new BlockPos(28, y, 13), Blocks.STONE);
            h.setBlock(new BlockPos(13, y, 28), Blocks.STONE);
            h.setBlock(new BlockPos(4, y, 28), Blocks.STONE);
        }
        Vec3 near = player.position(), far = near.add(-9, 0, 0);
        Vec3 east = h.absoluteVec(new Vec3(28, 2.62, 13.5)), south = h.absoluteVec(new Vec3(13.5, 2.62, 28));
        // From the far spot he is well to the side of the player's view: only the distance can refuse it.
        Vec3 farSouth = h.absoluteVec(new Vec3(4.5, 2.62, 28));
        boolean[] restless = {true}, drawn = {false};
        h.onEachTick(() -> {
            long t = h.getTick();
            if (!restless[0]) return;
            if (t <= 160) look(player, t / 20 % 2 == 0 ? east : south);
            drawn[0] |= looksAt(oleg, east) || looksAt(oleg, south) || looksAt(oleg, farSouth);
        });
        h.startSequence()
                .thenIdle(160).thenExecute(() -> {
                    h.assertTrue(!drawn[0], "He followed eyes that never rested");
                    player.teleportTo(far.x, far.y, far.z);
                    look(player, farSouth);
                })
                .thenIdle(80).thenExecute(() -> {
                    h.assertTrue(!drawn[0], "He followed the eyes of a player far from him");
                    wall(h, Blocks.STONE);
                    player.teleportTo(near.x, near.y, near.z);
                    look(player, east);
                })
                .thenIdle(80).thenExecute(() -> {
                    h.assertTrue(!drawn[0], "He followed the eyes of a player he cannot see");
                    wall(h, Blocks.AIR);
                    restless[0] = false;
                    player.teleportTo(near.x, near.y, near.z);
                    look(player, south);
                })
                .thenIdle(30).thenExecute(() -> h.assertTrue(!looksAt(oleg, south), "He looked before the eyes had rested"))
                .thenIdle(25).thenExecute(() -> h.assertTrue(looksAt(oleg, south), "He did not look where the player was looking"))
                .thenIdle(60).thenExecute(() -> h.assertTrue(!looksAt(oleg, south), "He kept looking past three seconds"))
                .thenIdle(100).thenExecute(() -> h.assertTrue(!looksAt(oleg, south), "He looked again within the pause"))
                .thenIdle(100).thenExecute(() -> h.assertTrue(looksAt(oleg, south), "He did not look again after the pause"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "attention_crouch", timeoutTicks = 300)
    public static void heCrouchesBesideTheCrouchingPlayer(GameTestHelper h) {
        Scene s = scene(h);
        CompanionEntity oleg = s.oleg();
        ServerPlayer player = s.player();
        Vec3 near = player.position();
        h.startSequence()
                .thenIdle(5).thenExecute(() -> player.setPose(Pose.CROUCHING))
                .thenIdle(2).thenExecute(() -> h.assertTrue(oleg.getPose() == Pose.STANDING, "Down at once, with no beat"))
                .thenIdle(10).thenExecute(() -> {
                    h.assertTrue(oleg.getPose() == Pose.CROUCHING, "He did not crouch with the player: " + oleg.getPose());
                    player.setPose(Pose.STANDING);
                })
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(oleg.getPose() == Pose.STANDING, "He stayed down after the player stood up");
                    player.setPose(Pose.CROUCHING);
                })
                .thenIdle(10).thenExecute(() -> {
                    h.assertTrue(oleg.getPose() == Pose.CROUCHING, "He did not crouch a second time");
                    oleg.startOpen(player);
                })
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(oleg.getPose() == Pose.STANDING, "Still crouched with something to do");
                    oleg.stopOpen(player);
                })
                .thenIdle(10).thenExecute(() -> {
                    h.assertTrue(oleg.getPose() == Pose.CROUCHING, "Not down again once free");
                    player.teleportTo(near.x - 6, near.y, near.z);
                })
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(oleg.getPose() == Pose.STANDING, "Crouched with a player over six blocks away");
                    player.teleportTo(near.x, near.y, near.z);
                    wall(h, Blocks.STONE);
                })
                .thenIdle(12).thenExecute(() -> {
                    h.assertTrue(oleg.getPose() == Pose.STANDING, "Crouched with a player he cannot see");
                    wall(h, Blocks.AIR);
                })
                .thenIdle(10).thenExecute(() -> {
                    h.assertTrue(oleg.getPose() == Pose.CROUCHING, "Not down again in sight of him");
                    CompanionAttention.setOn(oleg, false);
                })
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(oleg.getPose() == Pose.STANDING, "Crouched with the habits switched off");
                    CompanionAttention.setOn(oleg, true);
                    offend(h, s);
                })
                .thenIdle(12).thenExecute(() -> h.assertTrue(oleg.getPose() == Pose.STANDING, "An offended companion copies the player"))
                .thenSucceed();
    }

    /** A crouch left on him would keep the fast stroke from ever laying him flat (CompanionSwimming turns only a standing one). */
    @GameTest(template = "tall_tree", batch = "attention_swim", timeoutTicks = 600)
    public static void hisCrouchDoesNotStayInTheWaterNorStopHisSwim(GameTestHelper h) {
        CompanionSwimTests.pool(h);
        CompanionEntity oleg = CompanionMarathonFixTests.spawn(h, 26, 6, 16);
        ServerPlayer player = CompanionMarathonFixTests.player(h, oleg);
        oleg.setFollowing(false);
        teleport(h, player, new Vec3(26.5, 6, 13.5));
        player.setPose(Pose.CROUCHING);
        h.startSequence()
                .thenIdle(20).thenExecute(() -> {
                    h.assertTrue(oleg.getPose() == Pose.CROUCHING, "He did not crouch with the player: " + oleg.getPose());
                    Vec3 water = h.absoluteVec(new Vec3(4.5, 3, 16.5));
                    oleg.teleportTo(water.x, water.y, water.z);
                    teleport(h, player, new Vec3(4.5, 4, 13.5));
                })
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(oleg.isInWater() && oleg.getPose() != Pose.CROUCHING, "Crouched in the water: " + oleg.getPose());
                    player.setPose(Pose.STANDING);
                    teleport(h, player, new Vec3(29.5, 6, 16.5));
                    oleg.setFollowing(true);
                })
                .thenWaitUntil(() -> h.assertTrue(oleg.isInWater() && oleg.getPose() == Pose.SWIMMING, "He does not swim: " + oleg.getPose()))
                .thenSucceed();
    }

    /** A free companion who stays put, on a bedrock floor, the player a few blocks off and looking past him. */
    private static Scene scene(GameTestHelper h) {
        CompanionEntity oleg = CompanionMultitaskSupport.setup(h);
        oleg.setFollowing(false);
        oleg.setLifestyle(false, false);
        ServerPlayer player = CompanionMultitaskSupport.owner(h, oleg);
        look(player, player.getEyePosition().add(-10, 0, -10));
        return new Scene(oleg, player);
    }

    /** Whether his eyes are held on this spot in this very tick. */
    private static boolean looksAt(CompanionEntity oleg, Vec3 spot) {
        var look = oleg.getLookControl();
        return look.isLookingAtTarget() && Math.abs(look.getWantedX() - spot.x) < .1 && Math.abs(look.getWantedZ() - spot.z) < .1;
    }

    private static void voice(GameTestHelper h, Vec3 at, SoundSource source) {
        h.getLevel().playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_AMBIENT, source, 1.0F, 1.0F);
    }

    private static void look(ServerPlayer player, Vec3 at) { player.lookAt(EntityAnchorArgument.Anchor.EYES, at); }

    private static void teleport(GameTestHelper h, ServerPlayer player, Vec3 at) {
        Vec3 spot = h.absoluteVec(at);
        player.teleportTo(spot.x, spot.y, spot.z);
    }

    /** A wall between him and the player of the scene, or its removal. */
    private static void wall(GameTestHelper h, net.minecraft.world.level.block.Block block) {
        for (int x = 11; x <= 19; x++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, 15), block);
    }

    /** Two days of blows take the bond below nought (see CompanionGazeTests.anOffendedCompanionLooksAway). */
    private static void offend(GameTestHelper h, Scene s) {
        var bonds = CompanionBonds.get(h.getLevel().getServer());
        for (long day = 1; day <= 2; day++)
            for (int i = 0; i < 2; i++) bonds.hitByPlayer(s.player().getUUID(), day, day * 10_000L + i * 700L, false);
        h.assertTrue(!s.oleg().gazeMeetsEyes(), "The bond did not fall below nought: " + s.oleg().gazeBondScore());
    }
}
