package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.SnapshotLines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;

/** What he says in the End and in the fight with the dragon. A dragon is near for every companion of the world: each scene of it is alone in its batch. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionEndTalkTests {
    private CompanionEndTalkTests() { }

    /** The dragon begins to fall to pieces, still alive for the game with one health: the fight is over for him at once, and he says so aloud, once. */
    @GameTest(template = "empty", batch = "end_talk_won", timeoutTicks = 300)
    public static void theDragonBeatenHeSaysSoAtOnce(GameTestHelper h) {
        won(h, dragon -> { dragon.setHealth(1); dragon.getPhaseManager().setPhase(EnderDragonPhase.DYING); });
    }

    /** Beaten over the portal it is dead within a tick, and the game no longer counts it among the living. */
    @GameTest(template = "empty", batch = "end_talk_won_there", timeoutTicks = 300)
    public static void theDragonBeatenOverThePortalHeSaysSoToo(GameTestHelper h) { won(h, dragon -> dragon.setHealth(0)); }

    private static void won(GameTestHelper h, java.util.function.Consumer<EnderDragon> beat) {
        CompanionEntity c = beside(h, h.getLevel());
        EnderDragon dragon = dragon(h);
        h.runAtTickTime(60, () -> {
            h.assertTrue(c.getActivityForAi().contains("дракон Края: здоровье"), "The model is not told of the dragon: " + c.getActivityForAi());
            h.assertTrue(CompanionEndCrystals.state(c).startsWith("fight=true"), "No fight: " + CompanionEndCrystals.state(c));
            h.assertTrue(!CompanionEndCrystals.said(c).contains(CompanionEndCrystals.WON), "Won before it was");
            beat.accept(dragon);
        });
        h.runAtTickTime(100, () -> h.assertTrue(c.autonomyLine().equals(CompanionEndCrystals.WON), "Not told: " + c.autonomyLine()));
        h.runAtTickTime(200, () -> {
            h.assertTrue(CompanionEndCrystals.said(c).stream().filter(CompanionEndCrystals.WON::equals).count() == 1, "Told " + CompanionEndCrystals.said(c));
            h.assertTrue(!c.getActivityForAi().contains("дракон Края: здоровье"), "Still at the dragon for the model: " + c.getActivityForAi());
            dragon.discard();
            h.succeed();
        });
    }

    /** With the dragon about he starts no small talk; the dragon gone, he does. */
    @GameTest(template = "empty", batch = "end_talk_fight", timeoutTicks = 200)
    public static void besideTheDragonThereIsNoSmallTalk(GameTestHelper h) {
        CompanionEntity c = beside(h, h.getLevel());
        EnderDragon dragon = dragon(h);
        h.runAtTickTime(30, () -> {
            Set<String> told = remarks(c);
            h.assertTrue(told.isEmpty(), "Small talk beside the dragon: " + told);
            dragon.discard();
        });
        h.runAtTickTime(60, () -> {
            h.assertTrue(!remarks(c).isEmpty(), "No small talk without it either: the scene shows nothing");
            h.succeed();
        });
    }

    /** A world loaded in the rain keeps it in the Nether and the End: neither a topic of his nor what the model is told of the place. */
    @GameTest(template = "empty", batch = "end_talk_rain", timeoutTicks = 100)
    public static void whereThereIsNoSkyThereIsNoRain(GameTestHelper h) {
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER), end = h.getLevel().getServer().getLevel(Level.END);
        float before = nether.getRainLevel(1), here = h.getLevel().getRainLevel(1);
        CompanionEntity home = beside(h, h.getLevel()), c = beside(h, nether);
        nether.setRainLevel(1); h.getLevel().setRainLevel(1);
        try {
            Set<String> told = remarks(c);
            h.assertTrue(!told.isEmpty() && told.stream().noneMatch(one -> one.contains("дождь")), "Of the rain in the Nether: " + told);
            h.assertTrue(remarks(home).stream().anyMatch(one -> one.contains("дождь")), "No word of the rain where it rains: the scene shows nothing");
            h.assertTrue(SnapshotLines.sky(nether).equals("Мы оба в Незере; дня, ночи и дождя тут нет"), "Nether: " + SnapshotLines.sky(nether));
            h.assertTrue(SnapshotLines.sky(end).equals("Мы оба в Крае; дня, ночи и дождя тут нет"), "End: " + SnapshotLines.sky(end));
            h.assertTrue(SnapshotLines.sky(h.getLevel()).matches("Время=.+; дождь=true"), "Overworld: " + SnapshotLines.sky(h.getLevel()));
        } finally { nether.setRainLevel(before); h.getLevel().setRainLevel(here); }
        h.succeed();
    }

    /** All he comes up with by himself when he is asked again and again, his pauses over each time. */
    private static Set<String> remarks(CompanionEntity c) {
        Set<String> told = new HashSet<>();
        int tick = c.tickCount;
        for (int i = 0; i < 60; i++) {
            CompoundTag saved = new CompoundTag(), cadence = new CompoundTag();
            c.social.save(saved);
            if (saved.contains("SocialCadence")) cadence = saved.getCompound("SocialCadence");
            cadence.putLong("Next", c.level().getGameTime());
            saved.put("SocialCadence", cadence);
            c.social.load(saved);
            c.tickCount = 12_000;
            c.social.updateExpression();
            int before = c.social.socialSequence();
            c.social.tick();
            if (c.social.socialSequence() != before) told.add(c.social.socialObservation());
        }
        c.tickCount = tick;
        return told;
    }

    /** Oleg with nothing to shoot with, told to stay, and his player three blocks off; into another world he is not put, only the scene ticks his talk. */
    private static CompanionEntity beside(GameTestHelper h, ServerLevel level) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = level == h.getLevel() ? h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16) : AICompanionMod.COMPANION.get().create(level);
        var player = h.makeMockServerPlayerInLevel();
        Vec3 at = h.absoluteVec(new Vec3(16.5, 1, 16.5));
        // Over the roof of the Nether, where there is nobody.
        if (level != h.getLevel()) at = new Vec3(at.x, 200, at.z);
        c.moveTo(at.x, at.y, at.z);
        player.teleportTo(level, at.x - 3, at.y, at.z, 0, 0);
        c.setOwnerId(player.getUUID());
        c.setFollowing(false);
        c.setLifestyle(false, true);
        if (level == h.getLevel()) {
            player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
            CompanionEvents.getOwnedCompanion(player);
        }
        return c;
    }

    /** A dragon without a mind, high over the arena. */
    private static EnderDragon dragon(GameTestHelper h) {
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(h.getLevel());
        Vec3 at = h.absoluteVec(new Vec3(16.5, 50, 16.5));
        dragon.setNoAi(true);
        dragon.moveTo(at.x, at.y, at.z, 0, 0);
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }
}
