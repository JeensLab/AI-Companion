package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.gametest.CompanionFixtureCleanup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Lava under the ground found by its sound (ticket 401: an hour in the mine at -57, then «не нашёл лавы»). A mountain with his mine in it, the
 * stairs going north; lava's height is put at {@link #LEVEL}, the lake lies two blocks under it in a cave of its own, behind solid rock.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLavaByEarTests {
    private static final int SIZE = 48, TOP = 21, LEVEL = 8, FOOT = 2, X = 24, Z = 24, TIMEOUT = 9000;

    @AfterBatch(batch = "lava_by_ear") public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Down his own stairs to the lava's height, along to the sound, and the obsidian of the lake; never hurt by the lava. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void heardBehindStoneTheLakeIsDugTo(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        pursue(h, f);
        h.onEachTick(() -> h.assertTrue(f.c.getHealth() >= f.c.getMaxHealth() && !f.c.isOnFire(), "Hurt at the lava: " + f.c.getHealth() + " " + state(h, f)));
        h.succeedWhen(() -> h.assertTrue(count(f.c, Items.OBSIDIAN) >= 10, "No obsidian from the lake he hears: " + state(h, f)));
    }

    /** «Стоп» on the stairs and again on the way to the sound (when that is dug, not walked); «продолжай» goes on each time. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void stoppedAndResumedHeStillGetsThere(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        pursue(h, f);
        int[] phase = {0, 0};
        h.onEachTick(() -> {
            boolean trip = f.c.work.job == CompanionWork.Job.EXPEDITION && CompanionLavaTrip.trip(f.c.work) && f.c.getY() < h.absolutePos(new BlockPos(0, TOP - 4, 0)).getY();
            boolean dig = CompanionLavaByEar.of(f.c).onTheWay();
            if (phase[0] == 0 && trip || phase[0] == 2 && dig) {
                CompanionEvents.executeAction(f.p, "stop", "", 1);
                phase[0]++;
                phase[1] = 0;
            } else if ((phase[0] == 1 || phase[0] == 3) && ++phase[1] == 40) {
                h.assertTrue(goal(h, f).state() == CompanionAgenda.State.HELD && !f.c.hasActiveWorkOrder(), "«Стоп» did not stop him: " + state(h, f));
                CompanionEvents.executeAction(f.p, "goal_resume", "", 1);
                phase[0]++;
            }
        });
        h.succeedWhen(() -> h.assertTrue(phase[0] >= 2 && phase[0] % 2 == 0 && count(f.c, Items.OBSIDIAN) >= 10, "Stopped " + phase[0] + ", " + state(h, f)));
    }

    /** Lava shut in the rock makes no sound, and that of a lake with air over it does not carry seventeen blocks. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = 1400)
    public static void neitherShutNorFarLavaIsHeard(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, false);
        BlockPos stand = h.absolutePos(new BlockPos(X, LEVEL, Z - (TOP + 1 - LEVEL)));
        BlockPos far = h.absolutePos(new BlockPos(X, LEVEL - 2, Z + 4));
        h.getLevel().setBlock(far, Blocks.LAVA.defaultBlockState(), 2 | 16);
        h.getLevel().setBlock(far.above(), Blocks.AIR.defaultBlockState(), 2 | 16);
        f.c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        f.c.work.job = CompanionWork.Job.EXPEDITION;
        var ear = CompanionLavaByEar.of(f.c);
        // A minute and a half of the game's looks at once: what can be heard is heard by then.
        for (int tick = 0; tick < 200000; tick++) ear.listen(h.getLevel());
        h.assertTrue(ear.heard() == 0, "Heard what makes no sound here: " + ear.heard());
        // Air over the shut lake, and it is heard: the scene is right.
        lake(h, 6, 16, true);
        for (int tick = 0; tick < 2000; tick++) ear.listen(h.getLevel());
        h.assertTrue(ear.heard() > 0, "The open lake is not heard");
        CompoundTag tag = new CompoundTag();
        ear.save(tag);
        int heard = ear.heard();
        ear.load(new CompoundTag());
        h.assertTrue(ear.heard() == 0, "Not cleared by a load");
        ear.load(tag);
        h.assertTrue(ear.heard() == heard, "Not kept in the save: " + ear.heard() + " of " + heard);
        f.c.work.job = null;
        h.succeed();
    }

    /** Nothing to hear: the last trip is over in its time, he comes up and asks, and does not go down again. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void theTripsRunOutAndHeComesUp(GameTestHelper h) {
        Fixture f = fixture(h);
        CompanionFarRange.setOn(f.c, false);
        pursue(h, f);
        goal(h, f).counter(CompanionLavaTrip.STEP)[0] = CompanionLavaTrip.LIMIT - CompanionLavaTrip.SILENT;
        int[] below = {0};
        h.onEachTick(() -> {
            if (f.c.work.job == CompanionWork.Job.EXPEDITION && CompanionLavaTrip.trip(f.c.work) && !f.c.mineSite().tunnels().isEmpty() && ++below[0] == 100)
                f.c.work.expedition.expireStep(h.getLevel());
        });
        h.succeedWhen(() -> {
            h.assertTrue(below[0] >= 100 && goal(h, f).state() == CompanionAgenda.State.BLOCKED, "Not asked yet: " + below[0] + " " + state(h, f));
            h.assertTrue(goal(h, f).counter(CompanionLavaTrip.STEP)[0] == CompanionLavaTrip.LIMIT && !CompanionFacts.of(f.c).belowMine(), "Not up after the last trip: " + state(h, f));
            h.assertTrue(goal(h, f).reason().contains("лавы"), "Not asked for the lava: " + state(h, f));
        });
    }

    /** «Искать лаву под землёй по звуку» off: the same mountain, and he does not go down for it. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = 3000)
    public static void switchedOffHeStaysUp(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        CompanionFarRange.setOn(f.c, false);
        CompanionLavaByEar.of(f.c).setOn(false);
        pursue(h, f);
        h.onEachTick(() -> h.assertTrue(!CompanionLavaTrip.trip(f.c.work), "Went down for lava: " + state(h, f)));
        h.succeedWhen(() -> h.assertTrue(goal(h, f).state() == CompanionAgenda.State.BLOCKED, "Not asked yet: " + state(h, f)));
    }

    /** A monster in his way at the starts of the dig, long to kill: after the fight he digs on from there, with no trip down made anew. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void foughtOnTheWayHeDigsOn(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        pursue(h, f);
        int[] fights = {0}, paused = {0}, trips = {0};
        boolean[] dug = {false}, down = {false};
        net.minecraft.world.entity.monster.Husk[] foe = {null};
        h.onEachTick(() -> {
            boolean dig = below(h, f);
            if (dig && !dug[0] && fights[0] < 3) {
                fights[0]++;
                foe[0] = foe(h, f);
            }
            if (foe[0] != null && foe[0].isAlive() && f.c.getTarget() == null) f.c.setTarget(foe[0]);
            if (goal(h, f).state() == CompanionAgenda.State.PAUSED_DANGER) paused[0]++;
            boolean trip = f.c.work.job == CompanionWork.Job.EXPEDITION && CompanionLavaTrip.trip(f.c.work);
            if (trip && !down[0]) trips[0]++;
            down[0] = trip; dug[0] = dig;
            h.assertTrue(trips[0] < 2, "Down anew after a fight: " + state(h, f));
        });
        h.succeedWhen(() -> h.assertTrue(paused[0] > 0 && count(f.c, Items.OBSIDIAN) >= 10, "Fights " + fights[0] + ", paused " + paused[0] + ", " + state(h, f)));
    }

    /** Heard on the last trip, and no way to it (bedrock about the lake): up and on the surface again, not left standing at the bottom. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = 20000)
    public static void heardOnTheLastTripAndNotReachedHeComesUp(GameTestHelper h) {
        Fixture f = fixture(h);
        for (int x = 5; x <= 15; x++) for (int z = 15; z <= 26; z++) for (int y = LEVEL - 3; y <= LEVEL + 3; y++) set(h, x, y, z, Blocks.BEDROCK);
        lake(h, 6, 16, true);
        CompanionFarRange.setOn(f.c, false);
        bow(f);
        pursue(h, f);
        goal(h, f).counter(CompanionLavaTrip.STEP)[0] = CompanionLavaTrip.LIMIT - CompanionLavaTrip.HEARD;
        int[] dug = {0};
        h.onEachTick(() -> {
            if (CompanionLavaByEar.of(f.c).onTheWay()) dug[0]++;
            // A goal that stops down there has him follow the player up afterwards: the place it stopped at counts.
            h.assertTrue(goal(h, f).state() != CompanionAgenda.State.BLOCKED || !CompanionFacts.of(f.c).belowMine(), "Stopped at the bottom: " + state(h, f));
        });
        h.succeedWhen(() -> h.assertTrue(dug[0] > 0 && goal(h, f).state() == CompanionAgenda.State.BLOCKED && !CompanionFacts.of(f.c).belowMine() && goal(h, f).reason().contains("лавы"),
                "Dug " + dug[0] + ", not up and asking: " + state(h, f)));
    }

    /** With the obsidian of the lake in the bag he comes up and lights the portal by the player. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = 14000)
    public static void fromTheLakeUpToALitPortal(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        bow(f);
        pursue(h, f);
        boolean[] ten = {false};
        h.onEachTick(() -> ten[0] |= count(f.c, Items.OBSIDIAN) >= 10 && CompanionFacts.of(f.c).belowMine());
        h.succeedWhen(() -> h.assertTrue(ten[0] && CompanionPortalBuild.known(f.c, h.getLevel(), f.p.blockPosition(), 16) != null, "No portal by the player, ten below " + ten[0] + ": " + state(h, f)));
    }

    /** His mine was begun again under the lava's height: he starts one from the surface for the trip. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = 14000)
    public static void aMineBegunAgainTooDeepIsNoEnd(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        f.c.mineSite().restart(f.c.mineSite().foot(), Direction.WEST);
        f.c.mineSite().buried(true);
        CompanionFarRange.setOn(f.c, false);
        pursue(h, f);
        h.succeedWhen(() -> h.assertTrue(count(f.c, Items.OBSIDIAN) >= 10, "No obsidian from the lake: " + state(h, f)));
    }

    /** The world is left and loaded again on his way to the sound: he still gets there. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void loadedAgainOnTheWayHeStillGetsThere(GameTestHelper h) {
        Fixture[] f = {fixture(h)};
        lake(h, 6, 16, true);
        pursue(h, f[0]);
        CompoundTag saved = new CompoundTag();
        int[] phase = {0};
        h.onEachTick(() -> {
            if (phase[0] == 0 && below(h, f[0])) {
                f[0].c.saveWithoutId(saved);
                f[0].c.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
                phase[0] = 1;
            } else if (phase[0] > 0 && phase[0] < 20 && ++phase[0] == 20) {
                CompanionEntity again = AICompanionMod.COMPANION.get().create(h.getLevel());
                again.load(saved);
                CompanionLavaByEar.of(again).feet = f[0].c.work.obsidian.seen.ear.feet;
                h.assertTrue(CompanionLavaByEar.of(again).heard() > 0, "What he heard is not kept");
                h.assertTrue(h.getLevel().addFreshEntity(again), "Not loaded again");
                f[0] = new Fixture(again, f[0].p);
            }
        });
        h.succeedWhen(() -> h.assertTrue(phase[0] == 20 && count(f[0].c, Items.OBSIDIAN) >= 10, "Loaded " + phase[0] + ", " + state(h, f[0])));
    }

    /** A steak eaten and a cobblestone spent below: enough is left, he goes on to the lava and does not climb out to top them up. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void aLittleEatenBelowHeGoesOnToTheLava(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        pursue(h, f);
        boolean[] spent = {false};
        net.minecraft.world.entity.monster.Husk[] foe = {null};
        h.onEachTick(() -> {
            if (!spent[0] && below(h, f)) { spent[0] = true; spend(f, 15, 63); foe[0] = foe(h, f); }
            if (foe[0] != null && foe[0].isAlive() && f.c.getTarget() == null) f.c.setTarget(foe[0]);
            h.assertTrue(count(f.c, Items.OBSIDIAN) >= 10 || !climbs(f), "Climbs for a little food or cobblestone: " + state(h, f));
        });
        h.succeedWhen(() -> h.assertTrue(spent[0] && count(f.c, Items.OBSIDIAN) >= 10, "No obsidian, spent " + spent[0] + ": " + state(h, f)));
    }

    /** Less than the mine's own ration left below: up for food. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void hungryBelowHeClimbsForFood(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        pursue(h, f);
        boolean[] spent = {false}, up = {false};
        net.minecraft.world.entity.monster.Husk[] foe = {null};
        h.onEachTick(() -> {
            if (!spent[0] && below(h, f)) { spent[0] = true; spend(f, 2, 64); foe[0] = foe(h, f); }
            if (foe[0] != null && foe[0].isAlive() && f.c.getTarget() == null) f.c.setTarget(foe[0]);
            up[0] |= spent[0] && climbs(f) && count(f.c, Items.OBSIDIAN) < 10;
        });
        h.succeedWhen(() -> h.assertTrue(up[0] && !CompanionFacts.of(f.c).belowMine(), "Not up for food: " + state(h, f)));
    }

    /** The player is down there with him: the portal is built there, with no way up first. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void withThePlayerBelowThePortalIsBuiltThere(GameTestHelper h) {
        Fixture f = fixture(h);
        for (int x = 26; x <= 40; x++) for (int z = 10; z <= 24; z++) for (int y = LEVEL; y <= LEVEL + 6; y++) set(h, x, y, z, y == LEVEL + 6 ? Blocks.GLOWSTONE : Blocks.AIR);
        BlockPos stand = h.absolutePos(new BlockPos(33, LEVEL, 17));
        f.p.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        f.c.teleportTo(stand.getX() - 1.5, stand.getY(), stand.getZ() + .5);
        bow(f);
        f.c.setItem(6, new ItemStack(Items.OBSIDIAN, 10));
        pursue(h, f);
        h.onEachTick(() -> h.assertTrue(!climbs(f), "Climbs away from the player: " + state(h, f)));
        h.succeedWhen(() -> h.assertTrue(CompanionPortalBuild.known(f.c, h.getLevel(), f.p.blockPosition(), 16) != null, "No portal by the player: " + state(h, f)));
    }

    /** In a two-high tunnel with the player beside him there is no place for the portal (game 31.12): up once, and it is built above though the player stays below. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void withNoPlaceBesideThePlayerBelowThePortalIsBuiltAbove(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        bow(f);
        pursue(h, f);
        int[] climbs = {0};
        boolean[] seen = {false, false};
        h.onEachTick(() -> {
            if (!seen[0] && below(h, f)) {
                seen[0] = true;
                f.p.teleportTo(f.c.getX(), f.c.getY(), f.c.getZ());
                f.c.setItem(6, new ItemStack(Items.OBSIDIAN, 10));
                CompanionEvents.executeAction(f.p, "stop", "", 1);
                CompanionEvents.executeAction(f.p, "goal_resume", "", 1);
            }
            if (climbs(f) && !seen[1]) climbs[0]++;
            seen[1] = climbs(f);
        });
        h.succeedWhen(() -> {
            BlockPos portal = seen[0] ? CompanionPortalBuild.known(f.c, h.getLevel(), f.c.blockPosition(), 16) : null;
            h.assertTrue(portal != null && portal.getY() >= h.absolutePos(new BlockPos(0, TOP - 1, 0)).getY() && f.p.getY() < h.absolutePos(new BlockPos(0, TOP - 4, 0)).getY(),
                    "Below " + seen[0] + ", climbs " + climbs[0] + ", portal " + portal + ": " + state(h, f));
            h.assertTrue(climbs[0] == 1, "Climbed " + climbs[0] + " times");
        });
    }

    /** Cut short on the stairs, a trip has not looked for lava at all: there is another for it. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void aTripCutShortOnTheStairsIsNotTheLast(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        CompanionFarRange.setOn(f.c, false);
        pursue(h, f);
        goal(h, f).counter(CompanionLavaTrip.STEP)[0] = CompanionLavaTrip.LIMIT - CompanionLavaTrip.SILENT;
        boolean[] cut = {false};
        h.onEachTick(() -> {
            int y = f.c.blockPosition().getY() - h.absolutePos(BlockPos.ZERO).getY();
            if (cut[0] || !CompanionLavaTrip.trip(f.c.work) || f.c.work.job != CompanionWork.Job.EXPEDITION || y > TOP - 3 || y < LEVEL + 4) return;
            f.c.work.expedition.expireStep(h.getLevel());
            cut[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(cut[0] && count(f.c, Items.OBSIDIAN) >= 10, "Cut " + cut[0] + ", no obsidian: " + state(h, f)));
    }

    /** No food and no game about: the trips are not spent on hunts that find nothing, and it is food he asks for. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = 14000)
    public static void withNothingToEatHeAsksForFood(GameTestHelper h) {
        Fixture f = fixture(h);
        lake(h, 6, 16, true);
        CompanionFarRange.setOn(f.c, false);
        bow(f);
        spend(f, 2, 64);
        pursue(h, f);
        h.succeedWhen(() -> {
            h.assertTrue(goal(h, f).state() == CompanionAgenda.State.BLOCKED, "Not asked yet: " + state(h, f));
            h.assertTrue(goal(h, f).counter(CompanionLavaTrip.STEP)[0] == 0 && goal(h, f).reason().contains("10 обсидиана — еды мало"), "Not asked for food: " + state(h, f));
        });
    }

    /** Switched off with him on the stairs: the trip is over and the lava asked for from the surface. */
    @GameTest(template = "marathon_cave", batch = "lava_by_ear", skyAccess = true, timeoutTicks = TIMEOUT)
    public static void switchedOffOnTheTripHeComesUp(GameTestHelper h) {
        Fixture f = fixture(h);
        CompanionFarRange.setOn(f.c, false);
        pursue(h, f);
        boolean[] off = {false};
        h.onEachTick(() -> {
            if (off[0] || !CompanionLavaTrip.trip(f.c.work) || f.c.work.job != CompanionWork.Job.EXPEDITION || f.c.getY() > h.absolutePos(new BlockPos(0, TOP - 4, 0)).getY()) return;
            CompanionLavaByEar.of(f.c).setOn(false);
            off[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(off[0] && goal(h, f).state() == CompanionAgenda.State.BLOCKED && !CompanionFacts.of(f.c).belowMine(), "Off " + off[0] + ", not up and asking: " + state(h, f)));
    }

    private record Fixture(CompanionEntity c, ServerPlayer p) { }

    /** Lava seven by eight at the corner, two blocks under the feet of {@link #LEVEL}, a shore round it, and the cave's air over both, or rock. */
    private static void lake(GameTestHelper h, int x, int z, boolean air) {
        for (int dx = 0; dx < 9; dx++) for (int dz = 0; dz < 10; dz++) for (int y = LEVEL - 1; y <= LEVEL + 2; y++) set(h, x + dx, y, z + dz, air ? Blocks.AIR : Blocks.DEEPSLATE);
        for (int dx = 1; dx < 8; dx++) for (int dz = 1; dz < 9; dz++) set(h, x + dx, LEVEL - 2, z + dz, Blocks.LAVA);
    }

    private static void set(GameTestHelper h, int x, int y, int z, Block block) { h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, z)), block.defaultBlockState(), 2 | 16); }

    /** The mountain, his mine to the diamonds' depth, and everything the dragon goal does before the ten obsidian is done: eight of those are in the bag. */
    private static Fixture fixture(GameTestHelper h) {
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) for (int y = 0; y <= TOP; y++)
            set(h, x, y, z, y == 0 || x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1 ? Blocks.BEDROCK : y < TOP - 2 ? Blocks.STONE : y < TOP ? Blocks.DIRT : Blocks.GRASS_BLOCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), X, TOP + 1, Z + 3);
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.setInvulnerable(true);
        p.teleportTo(c.getX() + 2, c.getY(), c.getZ());
        c.setOwnerId(p.getUUID());
        c.setSearchRadius(16);
        c.setLifestyle(false, false);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        ItemStack[] bag = {new ItemStack(Items.NETHERITE_PICKAXE), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.COBBLESTONE, 64),
                new ItemStack(Items.COOKED_BEEF, 16), new ItemStack(Items.FLINT_AND_STEEL), new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.OBSIDIAN, 8), new ItemStack(Items.TORCH, 32)};
        for (int i = 0; i < bag.length; i++) c.setItem(i, bag[i]);
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        CompanionLavaByEar.of(c).feet = h.absolutePos(new BlockPos(0, LEVEL, 0)).getY();
        BlockPos entrance = h.absolutePos(new BlockPos(X, TOP + 1, Z));
        c.mineSite().start(entrance, Direction.NORTH);
        for (BlockPos stand : CompanionShaftPlan.stands(entrance, Direction.NORTH, TOP + 1 - FOOT)) {
            for (BlockPos cell : CompanionShaftPlan.column(stand)) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
            if (!stand.equals(entrance)) c.mineSite().reached(stand);
        }
        return new Fixture(c, p);
    }

    private static void pursue(GameTestHelper h, Fixture f) {
        var taken = CompanionEvents.executeAction(f.p, "pursue_goal", "defeat_ender_dragon", 0);
        h.assertTrue(taken.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + taken.message());
    }

    /** Nothing is left for the goal to do meanwhile but the obsidian and the portal. */
    private static void bow(Fixture f) {
        f.c.setItem(8, new ItemStack(Items.BOW));
        f.c.setItem(9, new ItemStack(Items.ARROW, 64));
        f.c.setItem(10, new ItemStack(Items.ARROW, 32));
    }

    private static boolean climbs(Fixture f) { return f.c.work.job == CompanionWork.Job.EXPEDITION && CompanionExpedition.SURFACE.equals(f.c.work.requestedItem); }

    /** So many steaks and cobblestones left. */
    private static void spend(Fixture f, int steaks, int cobblestones) {
        for (int i = 0; i < f.c.getContainerSize(); i++) if (f.c.getItem(i).is(Items.COOKED_BEEF) || f.c.getItem(i).is(Items.COBBLESTONE)) f.c.setItem(i, ItemStack.EMPTY);
        f.c.setItem(12, new ItemStack(Items.COOKED_BEEF, steaks));
        f.c.setItem(13, new ItemStack(Items.COBBLESTONE, cobblestones));
    }

    /** A monster in his way that stands still and is long to kill: the step of the goal under way ends in the fight. */
    private static net.minecraft.world.entity.monster.Husk foe(GameTestHelper h, Fixture f) {
        var husk = net.minecraft.world.entity.EntityType.HUSK.create(h.getLevel());
        husk.moveTo(f.c.getX(), f.c.getY(), f.c.getZ(), 0, 0);
        husk.setNoAi(true);
        husk.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
        husk.setHealth(100);
        h.getLevel().addFreshEntity(husk);
        f.c.setTarget(husk);
        return husk;
    }

    /** At the obsidian work at the lava's height: on his way to the lake, dug to its sound or, near enough, straight to it. */
    private static boolean below(GameTestHelper h, Fixture f) { return f.c.work.job == CompanionWork.Job.OBSIDIAN && f.c.getY() < h.absolutePos(new BlockPos(0, LEVEL + 2, 0)).getY(); }

    private static Goal goal(GameTestHelper h, Fixture f) { return CompanionAgenda.goal(h.getLevel().getServer(), f.p.getUUID()); }

    private static int count(CompanionEntity c, Item item) { return CompanionFacts.of(c).carried(item); }

    private static String state(GameTestHelper h, Fixture f) {
        return goal(h, f).state() + " " + goal(h, f).reason() + " / " + f.c.getLastTaskResult() + " / " + f.c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString()
                + " / trips " + goal(h, f).counter(CompanionLavaTrip.STEP)[0] + " heard " + CompanionLavaByEar.of(f.c).heard() + " / " + f.c.getStoredItemsSummary();
    }
}
