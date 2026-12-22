package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionInstantLines.Event;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * His ready words on the weather and on a blast, with no model request. The weather is the world's, one for all, so every scene
 * of it has a batch of its own and puts the weather back after it. A blast is heard by every companion within thirty-two blocks,
 * the neighbour arena's too: each blast scene is alone in its batch, and the blasts that are to be heard by nobody go off over
 * his head, not towards a neighbour.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWorldTalkTests {
    private record Rig(CompanionEntity companion, ServerPlayer player) { }

    private static boolean rainBefore, thunderBefore;

    @BeforeBatch(batch = "world_talk_came_out")
    public static void cameOutRain(ServerLevel level) { remember(level); weather(level, true, false); }
    @AfterBatch(batch = "world_talk_came_out")
    public static void cameOutEnd(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "world_talk_begins")
    public static void beginsDry(ServerLevel level) { remember(level); weather(level, false, false); }
    @AfterBatch(batch = "world_talk_begins")
    public static void beginsEnd(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "world_talk_ended_indoors")
    public static void indoorsRain(ServerLevel level) { remember(level); weather(level, true, false); }
    @AfterBatch(batch = "world_talk_ended_indoors")
    public static void indoorsEnd(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "world_talk_speech_off")
    public static void speechOffRain(ServerLevel level) { remember(level); weather(level, true, false); }
    @AfterBatch(batch = "world_talk_speech_off")
    public static void speechOffEnd(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "world_talk_desert")
    public static void desertRain(ServerLevel level) { remember(level); weather(level, true, false); }
    @AfterBatch(batch = "world_talk_desert")
    public static void desertEnd(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "world_talk_snow")
    public static void snowRain(ServerLevel level) { remember(level); weather(level, true, true); }
    @AfterBatch(batch = "world_talk_snow")
    public static void snowEnd(ServerLevel level) { restore(level); }

    @GameTest(template = "empty", batch = "world_talk_came_out", timeoutTicks = 100, skyAccess = true)
    public static void rainFoundOnComingOutOfCoverIsSaidOnceInASpell(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        roof(h, Blocks.STONE);
        h.startSequence()
                .thenExecute(() -> look(h, c)).thenIdle(5)
                .thenExecute(() -> { silent(h, c, 0, "Spoke of rain under a roof"); look(h, c); }).thenIdle(5)
                .thenExecute(() -> {
                    silent(h, c, 0, "Spoke of rain under a roof");
                    roof(h, Blocks.AIR); look(h, c);
                }).thenIdle(5)
                .thenExecute(() -> { said(h, c, 1, Event.RAIN); roof(h, Blocks.STONE); look(h, c); }).thenIdle(5)
                .thenExecute(() -> { roof(h, Blocks.AIR); look(h, c); }).thenIdle(5)
                .thenExecute(() -> silent(h, c, 1, "The same rain was spoken of again"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "world_talk_begins", timeoutTicks = 200, skyAccess = true)
    public static void rainThunderAndTheEndOfItBegunUnderTheOpenSkyAreSaid(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        var level = h.getLevel();
        h.startSequence()
                .thenExecute(() -> look(h, c)).thenIdle(5)
                .thenExecute(() -> {
                    silent(h, c, 0, "Spoke of weather under a clear sky");
                    weather(level, true, false);
                    // His pause between two remarks has not run out: the word waits for a later look, it is not lost.
                    look(h, c, 20 * 60);
                }).thenIdle(5)
                .thenExecute(() -> { silent(h, c, 0, "Spoke over his own pause"); look(h, c); }).thenIdle(5)
                .thenExecute(() -> { said(h, c, 1, Event.RAIN); weather(level, true, true); look(h, c); }).thenIdle(5)
                .thenExecute(() -> { said(h, c, 2, Event.THUNDER); weather(level, false, false); look(h, c); }).thenIdle(5)
                .thenExecute(() -> { said(h, c, 3, Event.RAIN_OVER); look(h, c); }).thenIdle(5)
                .thenExecute(() -> silent(h, c, 3, "Spoke of the end again"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "world_talk_ended_indoors", timeoutTicks = 100, skyAccess = true)
    public static void rainThatEndedWhileHeWasUnderARoofIsNotSaid(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        h.startSequence()
                // Rain he already stands in as he comes into the world is no news.
                .thenExecute(() -> look(h, c)).thenIdle(5)
                .thenExecute(() -> {
                    silent(h, c, 0, "Spoke of rain that was on before him");
                    roof(h, Blocks.STONE); weather(h.getLevel(), false, false); look(h, c);
                }).thenIdle(5)
                .thenExecute(() -> { roof(h, Blocks.AIR); look(h, c); }).thenIdle(5)
                .thenExecute(() -> silent(h, c, 0, "Spoke of an end he did not see"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "world_talk_speech_off", timeoutTicks = 400, skyAccess = true)
    public static void withTalkingOffHeIsSilentAndAnEndMissedMeanwhileIsNoNews(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        roof(h, Blocks.STONE);
        h.startSequence()
                .thenExecute(() -> look(h, c)).thenIdle(5)
                .thenExecute(() -> { c.setLifestyle(false, false); roof(h, Blocks.AIR); look(h, c); }).thenIdle(5)
                .thenExecute(() -> silent(h, c, 0, "Spoke of rain with talking on his own off"))
                // The rain ends while he keeps quiet; switched on again long after, it is nothing to tell.
                .thenExecute(() -> weather(h.getLevel(), false, false)).thenIdle(220)
                .thenExecute(() -> { c.setLifestyle(false, true); look(h, c); }).thenIdle(5)
                .thenExecute(() -> {
                    silent(h, c, 0, "Spoke of an end long past");
                    weather(h.getLevel(), true, false); look(h, c);
                }).thenIdle(5)
                .thenExecute(() -> said(h, c, 1, Event.RAIN))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "world_talk_desert", timeoutTicks = 100, skyAccess = true)
    public static void noRainIsSpokenOfInADesert(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        paint(h, Biomes.DESERT);
        roof(h, Blocks.STONE);
        h.startSequence()
                .thenExecute(() -> look(h, c)).thenIdle(5)
                .thenExecute(() -> { roof(h, Blocks.AIR); look(h, c); }).thenIdle(5)
                .thenExecute(() -> {
                    int spoken = c.socialSequence();
                    paint(h, Biomes.PLAINS);
                    h.assertTrue(spoken == 0, "Spoke of rain in a desert: " + c.socialObservation());
                    // The same scene where it does rain: the silence was the desert's.
                    look(h, c);
                }).thenIdle(5)
                .thenExecute(() -> said(h, c, 1, Event.RAIN))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "world_talk_snow", timeoutTicks = 100, skyAccess = true)
    public static void whereItSnowsHeSpeaksOfSnowEvenInAThunderstorm(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        paint(h, Biomes.SNOWY_PLAINS);
        roof(h, Blocks.STONE);
        h.startSequence()
                .thenExecute(() -> look(h, c)).thenIdle(5)
                .thenExecute(() -> { roof(h, Blocks.AIR); look(h, c); }).thenIdle(5)
                .thenExecute(() -> {
                    paint(h, Biomes.PLAINS);
                    said(h, c, 1, Event.SNOW);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "world_talk_blast", timeoutTicks = 100, skyAccess = true)
    public static void aBlastNearbyGetsOneReadyWordInAWhile(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        h.startSequence().thenIdle(5)
                .thenExecute(() -> blast(h, c, 0, 24, 0)).thenIdle(3)
                .thenExecute(() -> {
                    String line = c.socialObservation();
                    h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isWarning(line), "No word on a blast: " + line);
                    h.assertTrue(Event.BLAST.lines().contains(CompanionConversation.stripLine(line)), "Not a blast line: " + line);
                    blast(h, c, 0, 24, 0);
                }).thenIdle(3)
                .thenExecute(() -> silent(h, c, 1, "A second blast got a second word at once"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "world_talk_blast_hurt_player", timeoutTicks = 200, skyAccess = true)
    public static void aBlastThatHurtThePlayerIsNoMatterForARemark(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        p.setGameMode(GameType.SURVIVAL);
        // A player just joined cannot be hurt for three seconds.
        h.startSequence().thenIdle(70)
                .thenExecute(() -> blast(h, c, p.getX() - c.getX() - 1, 0, p.getZ() - c.getZ())).thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() < p.getMaxHealth(), "The blast did not hurt the player");
                    silent(h, c, 0, "Joked at a blast that hurt the player");
                    // The pause was not spent on the silence.
                    p.hurtTime = 0;
                    blast(h, c, 0, 24, 0);
                }).thenIdle(3)
                .thenExecute(() -> said(h, c, 1, Event.BLAST))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "world_talk_blast_hurt_him", timeoutTicks = 100, skyAccess = true)
    public static void aBlastThatHurtHimIsNoMatterForARemark(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        h.startSequence().thenIdle(5)
                .thenExecute(() -> blast(h, c, 1.2, 0, 0)).thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(c.getHealth() < c.getMaxHealth(), "The blast did not hurt him");
                    h.assertFalse(Event.BLAST.lines().contains(CompanionConversation.stripLine(c.socialObservation())),
                            "Joked at a blast that hurt him: " + c.socialObservation());
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "world_talk_blast_quiet", timeoutTicks = 100, skyAccess = true)
    public static void noWordOnAFarBlastAGustACrystalOrWithSpeechOff(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        var level = h.getLevel();
        h.startSequence().thenIdle(5)
                .thenExecute(() -> blast(h, c, 0, 40, 0)).thenIdle(3)
                .thenExecute(() -> {
                    silent(h, c, 0, "Heard a blast forty blocks away");
                    var at = c.position().add(0, 24, 0);
                    // A wind charge's gust is no blast.
                    level.explode(null, at.x, at.y, at.z, 1F, Level.ExplosionInteraction.TRIGGER);
                }).thenIdle(3)
                .thenExecute(() -> {
                    silent(h, c, 0, "Took a gust for a blast");
                    // A crystal of the dragon's fight, shot by his own arrows.
                    var at = c.position().add(0, 24, 0);
                    var crystal = EntityType.END_CRYSTAL.create(level);
                    crystal.moveTo(at.x, at.y, at.z);
                    level.explode(crystal, at.x, at.y, at.z, 1F, Level.ExplosionInteraction.NONE);
                }).thenIdle(3)
                .thenExecute(() -> {
                    silent(h, c, 0, "Spoke of a crystal of the fight");
                    c.setLifestyle(false, false);
                    blast(h, c, 0, 24, 0);
                }).thenIdle(3)
                .thenExecute(() -> {
                    silent(h, c, 0, "Spoke with talking on his own off");
                    c.setLifestyle(false, true);
                    blast(h, c, 0, 24, 0);
                }).thenIdle(3)
                .thenExecute(() -> said(h, c, 1, Event.BLAST))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "world_talk_blast_warned", timeoutTicks = 100, skyAccess = true)
    public static void aBlastWhileAFuseWarningIsStillHeardGetsNoWord(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        BlockPos tnt = h.absolutePos(new BlockPos(19, 1, 16));
        h.startSequence().thenIdle(5)
                .thenExecute(() -> {
                    TntBlock.explode(h.getLevel(), tnt);
                    h.getLevel().getEntitiesOfClass(PrimedTnt.class, new AABB(tnt).inflate(2)).forEach(PrimedTnt::discard);
                    h.assertTrue(c.socialSequence() == 1, "No TNT warning: " + c.socialObservation());
                    blast(h, c, 0, 24, 0);
                }).thenIdle(3)
                .thenExecute(() -> silent(h, c, 1, "Spoke over a warning still being heard"))
                .thenSucceed();
    }

    /** A blast that breaks nothing, at an offset from him. */
    private static void blast(GameTestHelper h, CompanionEntity c, double dx, double dy, double dz) {
        Vec3 at = c.position().add(dx, dy, dz);
        h.getLevel().explode(null, at.x, at.y, at.z, 1F, Level.ExplosionInteraction.NONE);
    }

    /** His next look at the world, with the pause between two remarks run out and no topic seen. */
    private static void look(GameTestHelper h, CompanionEntity c) { look(h, c, 0); }

    /** The same with so many ticks of that pause still to run. */
    private static void look(GameTestHelper h, CompanionEntity c, int pause) {
        var saved = new CompoundTag(); c.addAdditionalSaveData(saved);
        var cadence = new CompoundTag(); cadence.putLong("Next", h.getLevel().getGameTime() + pause);
        saved.put("SocialCadence", cadence);
        c.readAdditionalSaveData(saved);
        c.setFollowing(false);
        c.tickCount = 398;
    }

    private static void silent(GameTestHelper h, CompanionEntity c, int sequence, String message) {
        h.assertTrue(c.socialSequence() == sequence, message + ": " + c.socialSequence() + " " + c.socialObservation());
    }

    /** A ready line of this event and no other words since the last check, nothing for the model. */
    private static void said(GameTestHelper h, CompanionEntity c, int sequence, Event event) {
        String line = c.socialObservation();
        h.assertTrue(c.socialSequence() == sequence && CompanionConversation.isLine(line)
                && event.lines().contains(CompanionConversation.stripLine(line)), "No " + event + " line: " + c.socialSequence() + " " + line);
    }

    private static void roof(GameTestHelper h, net.minecraft.world.level.block.Block block) {
        for (int x = 11; x < 22; x++) for (int z = 11; z < 22; z++) h.setBlock(x, 3, z, block);
    }

    private static void paint(GameTestHelper h, ResourceKey<Biome> biome) {
        var level = h.getLevel();
        var holder = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(biome);
        h.assertTrue(FillBiomeCommand.fill(level, h.absolutePos(new BlockPos(4, -4, 4)), h.absolutePos(new BlockPos(28, 12, 28)), holder)
                .left().isPresent(), "Could not prepare the test biome");
    }

    private static void remember(ServerLevel level) { rainBefore = level.isRaining(); thunderBefore = level.isThundering(); }

    private static void restore(ServerLevel level) { weather(level, rainBefore, thunderBefore); CompanionFixtureCleanup.afterAtomicTests(level); }

    /** The game fades rain and thunder in and out over seconds; their levels are set at once, both ways. */
    private static void weather(ServerLevel level, boolean rain, boolean thunder) {
        level.setWeatherParameters(rain ? 0 : 6000, rain ? 6000 : 0, rain, thunder);
        level.setRainLevel(rain ? 1 : 0);
        level.setThunderLevel(thunder ? 1 : 0);
    }

    private static Rig rig(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(x, 0, z, Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setFollowing(false); c.setLifestyle(false, true); c.tickCount = 300;
        return new Rig(c, p);
    }
}
