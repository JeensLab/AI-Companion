package dev.aicompanion.entity;

import com.mojang.authlib.GameProfile;
import dev.aicompanion.AICompanionMod;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** One companion after a death: the player's respawn does not forget him, and his own return does not kill him again. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOneAfterDeathTests {
    private static final String[] KEYS = {"aicompanion:canonical_companion", "aicompanion:last_chunk", "aicompanion:last_dimension",
            CompanionChunks.CHUNK_LOADING_ENABLED};

    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void playerRespawnKeepsTheRegisteredCompanion(GameTestHelper h) {
        ServerPlayer player = mock(h);
        CompoundTag data = player.getPersistentData();
        UUID unloaded = UUID.randomUUID(); // registered, his chunk is not loaded
        data.putUUID(KEYS[0], unloaded);
        data.putLong(KEYS[1], 42L);
        data.putString(KEYS[2], "minecraft:the_nether");
        data.putBoolean(KEYS[3], false);
        data.putBoolean("aicompanion:activity_offers_disabled", true);
        ServerPlayer respawned = mock(h);
        respawned.restoreFrom(player, false);
        CompoundTag kept = respawned.getPersistentData();
        for (String key : KEYS) h.assertTrue(data.get(key).equals(kept.get(key)), "Lost at respawn: " + key);
        h.assertTrue(kept.getBoolean("aicompanion:activity_offers_disabled"), "A setting of the player was lost at respawn");
        ServerPlayer fromTheEnd = mock(h);
        fromTheEnd.restoreFrom(player, true);
        for (String key : KEYS) h.assertTrue(data.get(key).equals(fromTheEnd.getPersistentData().get(key)), "Lost on the way out of the End: " + key);
        try {
            h.getLevel().getServer().getCommands().getDispatcher().execute("companion follow", respawned.createCommandSourceStack());
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { h.fail(e.getMessage()); }
        h.assertTrue(owned(h, respawned) == null && unloaded.equals(kept.getUUID(KEYS[0])), "A second companion was made");

        ServerPlayer stranger = mock(h);
        ServerPlayer again = mock(h);
        again.restoreFrom(stranger, false);
        for (String key : KEYS) h.assertTrue(!again.getPersistentData().contains(key), "Made up at respawn: " + key);
        h.succeed();
    }

    /** A player on a one-block pillar over lava: beside him is only air, so he comes back on the pillar itself. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void returnsOntoThePillarNotIntoTheLava(GameTestHelper h) {
        basin(h, 10, 22, 1, Blocks.LAVA);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(16, y, 16), Blocks.STONE);
        ServerPlayer owner = owner(h, 16.5, 4, 16.5);
        fallen(h, owner);
        h.succeedWhen(() -> {
            CompanionEntity back = owned(h, owner);
            h.assertTrue(back != null, "He has not come back");
            h.assertTrue(back.position().distanceTo(owner.position()) < .7 && !back.isInLava(), "Put over the lava: " + back.position());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void waitsWhileThePlayerIsDeadOrOverNothing(GameTestHelper h) {
        basin(h, 10, 22, 1, Blocks.LAVA);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(16, y, 16), Blocks.STONE);
        boolean[] spectator = {false};
        ServerPlayer owner = spectator(h, spectator);
        Vec3 start = h.absoluteVec(new Vec3(16.5, 4, 16.5));
        owner.teleportTo(start.x, start.y, start.z);
        owner.setHealth(0);
        fallen(h, owner);
        h.startSequence()
                .thenExecuteFor(25, () -> h.assertTrue(owned(h, owner) == null, "Came back to a dead player"))
                .thenExecute(() -> {
                    owner.setHealth(20);
                    Vec3 air = h.absoluteVec(new Vec3(13.5, 4, 13.5));
                    owner.teleportTo(air.x, air.y, air.z);
                })
                .thenExecuteFor(25, () -> h.assertTrue(owned(h, owner) == null, "Came back into the air over lava"))
                .thenExecute(() -> {
                    String said = summon(h, owner);
                    h.assertTrue(said.contains("вернётся") && owned(h, owner) == null, "Summon while he waits said: " + said);
                    spectator[0] = true;
                    Vec3 pillar = h.absoluteVec(new Vec3(16.5, 4, 16.5));
                    owner.teleportTo(pillar.x, pillar.y, pillar.z);
                })
                .thenExecuteFor(25, () -> h.assertTrue(owned(h, owner) == null, "Came back to a spectator"))
                .thenExecute(() -> spectator[0] = false)
                .thenWaitUntil(() -> h.assertTrue(owned(h, owner) != null, "Never came back to a safe player"))
                .thenSucceed();
    }

    /** The order to come after a respawn is forgotten: a companion whose chunk loads much later keeps to «жди». */
    // A batch of its own: other tests clear the happenings (and with them this order) while they run.
    @GameTest(template = "tall_tree", timeoutTicks = 800, batch = "companion_rejoin")
    public static void comesAfterARespawnOnlyForAWhile(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        ServerPlayer soonOwner = owner(h, 6.5, 1, 6.5);
        ServerPlayer lateOwner = owner(h, 20.5, 1, 6.5);
        CompanionEntity soon = respawnedWithUnloaded(h, soonOwner);
        CompanionEntity late = respawnedWithUnloaded(h, lateOwner);
        h.startSequence()
                .thenExecuteAfter(100, () -> load(h, soon, soonOwner, 6.5, 16.5))
                .thenWaitUntil(() -> h.assertTrue(soon.distanceTo(soonOwner) < 6 && soon.isFollowing(), "Did not come to the respawned player"))
                .thenExecuteAfter(500, () -> load(h, late, lateOwner, 20.5, 16.5))
                .thenExecuteAfter(40, () -> h.assertTrue(late.activeWorkId() == 0 && !late.isFollowing(), "An old order to come lifted «жди»"))
                .thenSucceed();
    }

    /** The player respawns while the chunk of his companion is not loaded: he is registered, but not in the world yet. */
    private static CompanionEntity respawnedWithUnloaded(GameTestHelper h, ServerPlayer owner) {
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(h.getLevel());
        owner.getPersistentData().putUUID(KEYS[0], companion.getUUID());
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(owner, false));
        return companion;
    }

    private static void load(GameTestHelper h, CompanionEntity companion, ServerPlayer owner, double x, double z) {
        companion.setOwnerId(owner.getUUID());
        companion.setFollowing(false);
        Vec3 at = h.absoluteVec(new Vec3(x, 1, z));
        companion.setPos(at);
        h.getLevel().addFreshEntity(companion);
    }

    private static String summon(GameTestHelper h, ServerPlayer owner) {
        StringBuilder said = new StringBuilder();
        CommandSource ear = new CommandSource() {
            @Override public void sendSystemMessage(Component message) { said.append(message.getString()); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        try { h.getLevel().getServer().getCommands().getDispatcher().execute("companion summon", owner.createCommandSourceStack().withSource(ear)); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { h.fail(e.getMessage()); }
        return said.toString();
    }

    /** The game test's mock player never is a spectator: this one is when told. */
    private static ServerPlayer spectator(GameTestHelper h, boolean[] on) {
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        ServerPlayer player = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation()) {
            @Override public boolean isSpectator() { return on[0]; }
            @Override public boolean isCreative() { return true; }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        return alone(h, player);
    }

    /** The counter-cases: on open ground as before; swimming, into the water by the player; in the saddle, onto the ground by the horse. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void returnsOnGroundInWaterAndByAHorse(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        basin(h, 2, 10, 3, Blocks.WATER);
        ServerPlayer swimmer = owner(h, 6.5, 2, 6.5);
        ServerPlayer walker = owner(h, 20.5, 1, 6.5);
        ServerPlayer rider = owner(h, 20.5, 1, 20.5);
        var horse = h.spawnWithNoFreeWill(EntityType.HORSE, new BlockPos(20, 1, 20));
        h.assertTrue(rider.startRiding(horse, true), "Could not mount the horse");
        fallen(h, swimmer);
        fallen(h, walker);
        fallen(h, rider);
        Vec3[] first = new Vec3[3];
        ServerPlayer[] owners = {swimmer, walker, rider};
        h.onEachTick(() -> {
            for (int i = 0; i < 3; i++) {
                CompanionEntity back = owned(h, owners[i]);
                if (first[i] == null && back != null) first[i] = back.position();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(first[0] != null && first[1] != null && first[2] != null, "Not all came back");
            h.assertTrue(first[0].distanceTo(swimmer.position()) < .7, "Not by the swimmer: " + first[0]);
            h.assertTrue(first[1].distanceTo(walker.position().add(1, 0, 1)) < .5, "Not beside the walker: " + first[1]);
            h.assertTrue(first[2].distanceTo(horse.position()) < 2 && Math.abs(first[2].y - horse.getY()) < .2, "Not by the horse: " + first[2]);
        });
    }

    /** A swimmer under a low roof fits, the companion does not: he waits and comes once the player is in the open. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void waitsUnderALowRoofForOpenWater(GameTestHelper h) {
        roofedPool(h);
        ServerPlayer owner = owner(h, 13.5, 1, 16.5);
        owner.setPose(Pose.SWIMMING);
        owner.setSwimming(true);
        fallen(h, owner);
        h.startSequence()
                .thenExecuteFor(65, () -> h.assertTrue(owned(h, owner) == null, "Came back under the roof"))
                .thenExecute(() -> {
                    Vec3 open = h.absoluteVec(new Vec3(20.5, 1, 16.5));
                    owner.teleportTo(open.x, open.y, open.z);
                })
                .thenWaitUntil(() -> h.assertTrue(owned(h, owner) != null, "Never came back in the open"))
                .thenExecuteFor(20, () -> assertUnhurt(h, owned(h, owner)))
                .thenSucceed();
    }

    /** At the edge of the roof there is open water one block off: he comes there at once, not into the stone. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void returnsIntoTheOpenWaterBesideARoof(GameTestHelper h) {
        roofedPool(h);
        ServerPlayer owner = owner(h, 17.5, 1, 16.5);
        owner.setPose(Pose.SWIMMING);
        owner.setSwimming(true);
        fallen(h, owner);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(owned(h, owner) != null, "He has not come back"))
                .thenExecute(() -> h.assertTrue(owned(h, owner).position().distanceTo(owner.position()) < 1.5,
                        "Not by the player: " + owned(h, owner).position()))
                .thenExecuteFor(20, () -> assertUnhurt(h, owned(h, owner)))
                .thenSucceed();
    }

    /** Review 23.12: at a step the first safe-looking place was on magma, with stone one side further. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void returnsBesideTheMagmaAtAStep(GameTestHelper h) {
        for (int x = 10; x <= 22; x++) for (int z = 10; z <= 22; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            if (x < 17 || z < 17) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        }
        h.setBlock(new BlockPos(17, 1, 16), Blocks.MAGMA_BLOCK);
        ServerPlayer owner = owner(h, 16.5, 2, 16.5);
        fallen(h, owner);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(owned(h, owner) != null, "He has not come back"))
                .thenExecuteFor(100, () -> assertUnhurt(h, owned(h, owner)))
                .thenSucceed();
    }

    /** The player stands off the middle of a block, so half of the companion's feet would be over the next one. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void returnsWhereBothFeetAreSafe(GameTestHelper h) {
        for (int x = 10; x <= 22; x++) for (int z = 10; z <= 22; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(16, 0, 17), Blocks.LAVA);
        h.setBlock(new BlockPos(17, 0, 16), Blocks.MAGMA_BLOCK);
        h.setBlock(new BlockPos(14, 0, 16), Blocks.POWDER_SNOW);
        h.setBlock(new BlockPos(15, 0, 15), Blocks.MAGMA_BLOCK);
        ServerPlayer owner = owner(h, 16.2, 1, 16.5);
        fallen(h, owner);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(owned(h, owner) != null, "He has not come back"))
                .thenExecute(() -> {
                    Vec3 at = h.relativeVec(owned(h, owner).position());
                    h.assertTrue(at.distanceTo(new Vec3(17.2, 1, 15.5)) < .3, "Came back at " + at);
                })
                .thenExecuteFor(20, () -> assertUnhurt(h, owned(h, owner)))
                .thenSucceed();
    }

    /** Every place round the player hurts in its own way: he waits, says so to a summon and comes once the player has left. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void waitsWhileEveryPlaceHurts(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(8, 0, 8), Blocks.MAGMA_BLOCK);
        h.setBlock(new BlockPos(9, 0, 9), Blocks.MAGMA_BLOCK);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CAMPFIRE);
        h.setBlock(new BlockPos(8, 0, 9), Blocks.SOUL_SOIL);
        h.setBlock(new BlockPos(8, 1, 9), Blocks.SOUL_FIRE);
        h.setBlock(new BlockPos(7, 0, 8), Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(7, 1, 8), Blocks.SWEET_BERRY_BUSH);
        h.setBlock(new BlockPos(8, 0, 7), Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(8, 1, 7), Blocks.WITHER_ROSE);
        h.setBlock(new BlockPos(9, 0, 7), Blocks.LAVA);
        h.setBlock(new BlockPos(7, 0, 9), Blocks.SAND);
        h.setBlock(new BlockPos(7, 1, 9), Blocks.CACTUS);
        h.setBlock(new BlockPos(7, 1, 7), Blocks.NETHER_PORTAL); // takes a mob to the Nether with no delay
        ServerPlayer owner = owner(h, 8.5, 1, 8.5);
        fallen(h, owner);
        h.startSequence()
                .thenExecuteFor(45, () -> h.assertTrue(owned(h, owner) == null, "Came back onto " + owned(h, owner)))
                .thenExecute(() -> {
                    String said = summon(h, owner);
                    h.assertTrue(said.contains("вернётся") && owned(h, owner) == null, "Summon while he waits said: " + said);
                    Vec3 safe = h.absoluteVec(new Vec3(20.5, 1, 20.5));
                    owner.teleportTo(safe.x, safe.y, safe.z);
                })
                .thenWaitUntil(() -> h.assertTrue(owned(h, owner) != null, "Never came back on safe ground"))
                .thenExecuteFor(60, () -> assertUnhurt(h, owned(h, owner)))
                .thenSucceed();
    }

    /** Magma at the bottom drags a swimmer down onto it through any depth of water: he waits for other water. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void waitsOverAMagmaBottom(GameTestHelper h) {
        basin(h, 10, 22, 4, Blocks.WATER);
        for (int x = 11; x <= 21; x++) for (int z = 11; z <= 21; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.MAGMA_BLOCK);
        ServerPlayer owner = owner(h, 16.5, 3, 16.5);
        fallen(h, owner);
        h.startSequence()
                .thenExecuteFor(45, () -> h.assertTrue(owned(h, owner) == null, "Came back over the magma"))
                .thenExecute(() -> {
                    for (int x = 11; x <= 21; x++) for (int z = 11; z <= 21; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
                })
                .thenWaitUntil(() -> h.assertTrue(owned(h, owner) != null, "Never came back into harmless water"))
                .thenExecuteFor(20, () -> assertUnhurt(h, owned(h, owner)))
                .thenSucceed();
    }

    /** Killed before he could pick up the diamond he had just mined: the one who comes back fetches it with what fell out of the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void takesWhatTheDeadOneHadJustMined(GameTestHelper h) { harvestAfterDeath(h, 5); }

    /** The same with an empty bag: the diamond alone is worth the way back. */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void goesBackForTheHarvestAlone(GameTestHelper h) { harvestAfterDeath(h, 0); }

    private static void harvestAfterDeath(GameTestHelper h, int ingots) {
        ServerPlayer owner = ownerOnBedrock(h);
        CompanionEntity dead = companionOf(h, owner, new BlockPos(20, 1, 20));
        if (ingots > 0) dead.setItem(0, new ItemStack(Items.IRON_INGOT, ingots));
        dead.dropHarvest(h.absolutePos(new BlockPos(25, 1, 20)), List.of(new ItemStack(Items.DIAMOND), new ItemStack(Items.COBBLESTONE)));
        dead.kill();
        // The cobblestone is not worth a walk, but it is no longer the dead one's harvest, which nobody else takes up.
        var lying = h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds());
        h.assertTrue(lying.stream().anyMatch(item -> item.getItem().is(Items.COBBLESTONE)), "No cobblestone was mined: " + lying);
        h.assertTrue(lying.stream().noneMatch(item -> item.getPersistentData().contains("aicompanion:harvester")), "The dead one's tag stays on what he mined");
        fallen(h, owner);
        h.succeedWhen(() -> carries(h, owned(h, owner), new ItemStack(Items.DIAMOND), new ItemStack(Items.IRON_INGOT, ingots)));
    }

    /**
     * He dies again on the way to his things: a goal had put them on his pickup list, as his harvest, and they stayed the dead one's for
     * ever («не берётся»). The next one fetches them.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 800)
    public static void takesHisThingsAfterDyingOnTheWayToThem(GameTestHelper h) {
        ServerPlayer owner = ownerOnBedrock(h);
        CompanionEntity first = companionOf(h, owner, new BlockPos(25, 1, 25));
        first.setItem(0, new ItemStack(Items.DIAMOND, 3));
        first.kill();
        fallen(h, owner);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(owned(h, owner) != null, "He did not come back"))
                .thenExecute(() -> {
                    CompanionEntity second = owned(h, owner);
                    // What a goal does with the things of a death (CompanionAgenda.recover).
                    second.claimDrops(h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds(), item -> item.getPersistentData().hasUUID(CompanionBag.BELONGINGS)));
                    h.assertTrue(second.hasPendingLoot(), "The things did not go on his pickup list");
                    second.kill();
                    fallen(h, owner);
                })
                .thenWaitUntil(() -> carries(h, owned(h, owner), new ItemStack(Items.DIAMOND, 3)))
                .thenSucceed();
    }

    private static void carries(GameTestHelper h, CompanionEntity back, ItemStack... all) {
        h.assertTrue(back != null, "He did not come back");
        String state = back.getStoredItemsSummary() + ", said «" + back.deathTrip.lastLine() + "», lying: "
                + h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds()).stream().map(item -> item.getItem().toString()).toList();
        for (ItemStack stack : all) h.assertTrue(stack.isEmpty() || back.countItem(stack.getItem()) == stack.getCount(), stack + " is not with him: " + state);
        h.assertTrue(back.deathTrip.lastLine().equals("Забрал свои вещи."), "The walk ended otherwise: " + state);
    }

    private static ServerPlayer ownerOnBedrock(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        return owner(h, 8.5, 1, 8.5);
    }

    private static CompanionEntity companionOf(GameTestHelper h, ServerPlayer owner, BlockPos at) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), at);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID(KEYS[0], companion.getUUID());
        return companion;
    }

    /** One block of water, the western half of it under stone. */
    private static void roofedPool(GameTestHelper h) {
        basin(h, 10, 22, 1, Blocks.WATER);
        for (int x = 10; x <= 17; x++) for (int z = 10; z <= 22; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
    }

    private static void assertUnhurt(GameTestHelper h, CompanionEntity back) {
        h.assertTrue(back != null && !back.isInWall() && back.getHealth() == back.getMaxHealth(),
                back == null ? "He is gone" : "In the stone: " + back.position() + ", health " + back.getHealth());
    }

    /** A square pool with glass round it, on bedrock: the walls at its edges, the fluid inside up to the given height. */
    private static void basin(GameTestHelper h, int from, int to, int depth, Block fluid) {
        for (int x = from; x <= to; x++) for (int z = from; z <= to; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean wall = x == from || x == to || z == from || z == to;
            for (int y = 1; y <= depth; y++) h.setBlock(new BlockPos(x, y, z), wall ? Blocks.GLASS : fluid);
        }
    }

    private static ServerPlayer owner(GameTestHelper h, double x, double y, double z) {
        ServerPlayer owner = mock(h);
        Vec3 at = h.absoluteVec(new Vec3(x, y, z));
        owner.teleportTo(at.x, at.y, at.z);
        return owner;
    }

    /** A mock player without the companion his login made at the world's spawn. */
    private static ServerPlayer mock(GameTestHelper h) {
        return alone(h, h.makeMockServerPlayerInLevel());
    }

    private static ServerPlayer alone(GameTestHelper h, ServerPlayer player) {
        for (CompanionEntity made = owned(h, player); made != null; made = owned(h, player)) made.discard();
        for (String key : KEYS) player.getPersistentData().remove(key);
        return player;
    }

    /** His companion died and the wait is over: the server's own tick brings him back. */
    private static void fallen(GameTestHelper h, ServerPlayer owner) {
        var server = h.getLevel().getServer();
        CompanionMemorial.get(server).died(owner.getUUID(), UUID.randomUUID(), new CompoundTag(), server.overworld().getGameTime() - 1);
    }

    private static CompanionEntity owned(GameTestHelper h, ServerPlayer owner) {
        for (var level : h.getLevel().getServer().getAllLevels()) for (var entity : level.getAllEntities())
            if (entity instanceof CompanionEntity companion && companion.isAlive() && owner.getUUID().equals(companion.getOwnerId())) return companion;
        return null;
    }
}
