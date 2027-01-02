package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The player's companion is never gone for good with a game that died before a save, and there are not two of him after it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLostTests {
    private static final String[] KEYS = {"aicompanion:canonical_companion", "aicompanion:last_chunk", "aicompanion:last_dimension",
            CompanionChunks.CHUNK_LOADING_ENABLED};

    /**
     * The game was killed after he had walked away from the place of the last save: the player is registered to a companion no chunk holds.
     * He is counted as lost and one without a memory comes. If he turns up after all, he is the player's again with all he remembers, and
     * the one who stood in for him gives him his bag and is gone.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void lostInACrashHeComesBackAndIsOne(GameTestHelper h) { lostAndFound(h, true); }

    /** The same while the one who stood in for him is in a chunk that is not loaded: there are not two of them, now or when it loads. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void foundWhileTheNewOneIsAwayHeIsHisPlayersAgain(GameTestHelper h) { lostAndFound(h, false); }

    private static void lostAndFound(GameTestHelper h, boolean together) {
        ServerLevel level = h.getLevel();
        ServerPlayer owner = owner(h);
        CompanionEntity late = AICompanionMod.COMPANION.get().create(level);
        CompoundTag data = owner.getPersistentData();
        data.putUUID(KEYS[0], late.getUUID());
        data.putLong(KEYS[1], owner.chunkPosition().toLong());
        data.putString(KEYS[2], level.dimension().location().toString());
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(owned(h, owner) != null, "He is gone from the world for ever"))
                .thenExecute(() -> {
                    CompanionEntity back = owned(h, owner);
                    h.assertTrue(back.distanceTo(owner) < 3 && back.getUUID().equals(data.getUUID(KEYS[0])), "Not the registered one by the player: " + back);
                    back.setItem(0, new ItemStack(Items.EMERALD, 2));
                    // In the middle of a column of the mine.
                    back.work.mine.hold(back.blockPosition(), List.of(new ItemStack(Items.COBBLESTONE, 5)));
                    CompoundTag away = new CompoundTag();
                    back.saveWithoutId(away);
                    if (!together) back.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    late.setItem(0, new ItemStack(Items.DIAMOND, 3));
                    late.places.nameHome(h.absolutePos(new BlockPos(4, 1, 4)));
                    load(h, late, owner.getUUID(), 10.5, 10.5);
                    h.assertTrue(CompanionEvents.getOwnedCompanion(owner) == late && late.places.home() != null, "The one who remembers is not the player's");
                    if (!together) {
                        CompanionEntity again = AICompanionMod.COMPANION.get().create(level);
                        again.load(away);
                        level.addFreshEntity(again);
                    }
                    h.assertTrue(back.isRemoved() && level.getEntity(back.getUUID()) == null, "Two of them");
                    h.assertTrue(carries(late, Items.DIAMOND) == 3 && carries(late, Items.EMERALD) == 2, "The bags were not put together");
                    int stone = carries(late, Items.COBBLESTONE) + level.getEntitiesOfClass(ItemEntity.class, h.getBounds(), item -> item.getItem().is(Items.COBBLESTONE))
                            .stream().mapToInt(item -> item.getItem().getCount()).sum();
                    h.assertTrue(stone == 5, "Of 5 blocks held back in the mine there are " + stone);
                })
                .thenSucceed();
    }

    /**
     * The player's file is another age than the world: a server killed at its stop had written the players only, or the player left and the
     * companion strolled on without him. He is looked for where the world has him as well, and is not counted as lost before that.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void notWhereHisPlayerLeftHimHeIsFoundWhereTheWorldHasHim(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer owner = owner(h);
        BlockPos far = h.absolutePos(new BlockPos(16, 1, 16)).west(2400);
        ChunkPos saved = new ChunkPos(far);
        level.setChunkForced(saved.x, saved.z, true);
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(level);
        companion.setNoAi(true);
        companion.setNoGravity(true);
        companion.setOwnerId(owner.getUUID());
        companion.setPos(Vec3.atCenterOf(far));
        companion.setItem(0, new ItemStack(Items.DIAMOND, 3));
        companion.places.nameHome(far);
        UUID id = companion.getUUID();
        CompoundTag data = owner.getPersistentData();
        data.putUUID(KEYS[0], id);
        data.putBoolean(KEYS[3], false);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(level.areEntitiesLoaded(saved.toLong()), "The far chunk did not load"))
                .thenExecute(() -> level.addFreshEntity(companion))
                .thenExecuteAfter(25, () -> level.setChunkForced(saved.x, saved.z, false))
                .thenWaitUntil(() -> h.assertTrue(!level.areEntitiesLoaded(saved.toLong()), "The far chunk did not unload"))
                .thenExecute(() -> {
                    // The world is opened again; the two were here together when the player's file was written.
                    CompanionChunks.SEEN.remove(id);
                    data.putLong(KEYS[1], owner.chunkPosition().toLong());
                })
                .thenWaitUntil(() -> h.assertTrue(level.getEntity(id) != null || !data.hasUUID(KEYS[0]) || !id.equals(data.getUUID(KEYS[0])), "He is not looked for"))
                .thenExecute(() -> {
                    h.assertTrue(level.getEntity(id) instanceof CompanionEntity found && CompanionEvents.getOwnedCompanion(owner) == found
                            && carries(found, Items.DIAMOND) == 3 && found.places.home() != null, "Counted as lost while the disk has him");
                    level.getEntity(id).discard();
                })
                .thenSucceed();
    }

    /** His player is not in the game and he strolls on: the world keeps his place, the player's file cannot. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void hisPlaceIsKeptWhileHisPlayerIsAway(GameTestHelper h) {
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(h.getLevel());
        companion.setNoAi(true);
        companion.setNoGravity(true);
        load(h, companion, UUID.randomUUID(), 2.5, 2.5);
        h.startSequence()
                .thenExecuteAfter(25, () -> {
                    h.assertTrue(keptAt(h, companion), "His place is not kept with the world");
                    companion.setPos(h.absoluteVec(new Vec3(29.5, 1, 29.5)));
                })
                .thenExecuteAfter(25, () -> h.assertTrue(keptAt(h, companion), "His place is kept as it was a chunk ago"))
                .thenSucceed();
    }

    private static boolean keptAt(GameTestHelper h, CompanionEntity companion) {
        var registries = h.getLevel().registryAccess();
        // As the world opened again reads it.
        CompoundTag file = CompanionLastChunks.get(h.getLevel().getServer()).save(new CompoundTag(), registries);
        return CompanionLastChunks.load(file, registries).of(companion.getUUID())
                .contains(GlobalPos.of(h.getLevel().dimension(), companion.chunkPosition().getWorldPosition()));
    }

    /**
     * The game writes a chunk anew as it unloads: after he had walked away his only saved copy was wiped, and a crash before the next
     * save left him nowhere. The chunk of the last save stays loaded until he is saved where he is now, and no longer.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void theChunkOfHisLastSaveWaitsForTheNextOne(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer owner = owner(h);
        BlockPos far = h.absolutePos(new BlockPos(16, 1, 16)).west(1600);
        ChunkPos saved = new ChunkPos(far);
        level.setChunkForced(saved.x, saved.z, true);
        level.getChunk(saved.x, saved.z);
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(level);
        companion.setNoAi(true);
        companion.setNoGravity(true);
        companion.setOwnerId(owner.getUUID());
        companion.setPos(Vec3.atCenterOf(far));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(level.areEntitiesLoaded(saved.toLong()), "The far chunk did not load"))
                .thenExecute(() -> {
                    level.addFreshEntity(companion);
                    NeoForge.EVENT_BUS.post(new LevelEvent.Save(level));
                })
                .thenExecuteAfter(25, () -> {
                    level.setChunkForced(saved.x, saved.z, false);
                    companion.teleportTo(owner.getX(), owner.getY(), owner.getZ());
                })
                // Any save of the level frees it, the server's own too.
                .thenExecuteFor(300, () -> h.assertTrue(level.areEntitiesLoaded(saved.toLong()) || !saved.equals(CompanionChunks.savedIn(companion.getUUID())),
                        "The chunk with his only saved copy was unloaded"))
                .thenExecute(() -> NeoForge.EVENT_BUS.post(new LevelEvent.Save(level)))
                .thenWaitUntil(() -> h.assertTrue(!level.areEntitiesLoaded(saved.toLong()), "The old chunk is held after the save"))
                .thenSucceed();
    }

    /**
     * Through a portal nothing holds the chunk he has left: with his player gone too, or with «Работа вдали» off, it may be unloaded
     * within the second between two passes. The batch: see below.
     */
    @GameTest(template = "tall_tree", batch = "oleg_unloaded", timeoutTicks = 6000)
    public static void behindAPortalTheChunkOfHisLastSaveWaitsToo(GameTestHelper h) {
        ServerLevel level = h.getLevel(), nether = level.getServer().getLevel(Level.NETHER);
        BlockPos far = h.absolutePos(new BlockPos(16, 1, 16)).west(4800);
        ChunkPos saved = new ChunkPos(far), there = new ChunkPos(far.west(160));
        // Other coordinates beyond the portal: a save of the server's own within the scene lets the old chunk go, and by the same ones it is not told (CI 02.01, #929).
        level.setChunkForced(saved.x, saved.z, true);
        nether.setChunkForced(there.x, there.z, true);
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(level);
        companion.setNoAi(true);
        companion.setNoGravity(true);
        companion.setOwnerId(UUID.randomUUID());
        companion.setPos(Vec3.atCenterOf(far));
        UUID id = companion.getUUID();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(level.areEntitiesLoaded(saved.toLong()) && nether.areEntitiesLoaded(there.toLong()), "The far chunks did not load"))
                .thenExecute(() -> level.addFreshEntity(companion))
                // Right after a pass: the next one is a second away.
                .thenWaitUntil(() -> h.assertTrue(level.getServer().getTickCount() % 20 == 1, "Not the tick after a pass"))
                .thenExecute(() -> {
                    level.setChunkForced(saved.x, saved.z, false);
                    companion.teleportTo(nether, far.getX() - 160 + .5, 130, far.getZ() + .5, Set.of(), 0, 0);
                    h.assertTrue(nether.getEntity(id) != null, "He is not in the Nether");
                })
                .thenExecuteFor(200, () -> h.assertTrue(level.areEntitiesLoaded(saved.toLong()) || !saved.equals(CompanionChunks.savedIn(id)),
                        "The chunk with his only saved copy was unloaded"))
                .thenExecute(() -> {
                    nether.getEntity(id).discard();
                    nether.setChunkForced(there.x, there.z, false);
                })
                .thenSucceed();
    }

    /**
     * He walks away from the chunk of the last save without his player, and the chunk he has come to is unloaded and written with him. The
     * older copy of him may not wait on the disk for the next save: a game that dies before it would have two of him, each with his things.
     * A batch of its own: the save another scene plays would let the older copy go.
     */
    @GameTest(template = "tall_tree", batch = "oleg_unloaded", timeoutTicks = 6000)
    public static void unloadedAwayFromHisLastSaveHeIsOnTheDiskOnce(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos from = h.absolutePos(new BlockPos(16, 1, 16)).west(3200), to = from.west(80);
        ChunkPos saved = new ChunkPos(from), now = new ChunkPos(to);
        for (ChunkPos chunk : List.of(saved, now)) level.setChunkForced(chunk.x, chunk.z, true);
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(level);
        companion.setNoAi(true);
        companion.setNoGravity(true);
        companion.setOwnerId(UUID.randomUUID());
        companion.setPos(Vec3.atCenterOf(from));
        companion.setItem(0, new ItemStack(Items.DIAMOND, 3));
        UUID id = companion.getUUID();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(level.areEntitiesLoaded(saved.toLong()) && level.areEntitiesLoaded(now.toLong()), "The far chunks did not load"))
                // Written to the disk by the game itself, and read from it.
                .thenExecute(() -> { level.addFreshEntity(companion); level.setChunkForced(saved.x, saved.z, false); })
                .thenWaitUntil(() -> h.assertTrue(!level.areEntitiesLoaded(saved.toLong()), "The first chunk did not unload"))
                .thenExecute(() -> level.setChunkForced(saved.x, saved.z, true))
                .thenWaitUntil(() -> h.assertTrue(level.getEntity(id) != null, "He is not on the disk at all"))
                .thenExecuteAfter(25, () -> level.getEntity(id).teleportTo(to.getX() + .5, to.getY(), to.getZ() + .5))
                .thenExecuteAfter(25, () -> { for (ChunkPos chunk : List.of(saved, now)) level.setChunkForced(chunk.x, chunk.z, false); })
                .thenWaitUntil(() -> h.assertTrue(!level.areEntitiesLoaded(now.toLong()), "The chunk he is in did not unload"))
                .thenExecute(() -> h.assertTrue(onDisk(level).of(id).contains(GlobalPos.of(level.dimension(), now.getWorldPosition())), "His place is not on the disk"))
                // Not longer: the server's own save, once in 6000 ticks, would let it go as well.
                .thenExecuteAfter(200, () -> h.assertTrue(!level.areEntitiesLoaded(saved.toLong()), "The older copy of him waits on the disk for a save"))
                // The game has died; the world is opened again and both places are looked at.
                .thenExecute(() -> level.setChunkForced(saved.x, saved.z, true))
                .thenWaitUntil(() -> h.assertTrue(level.areEntitiesLoaded(saved.toLong()), "The first chunk did not load again"))
                .thenExecute(() -> {
                    h.assertTrue(level.getEntity(id) == null, "Two of him on the disk: " + level.getEntity(id) + ", the older place is " + saved);
                    level.setChunkForced(now.x, now.z, true);
                })
                .thenWaitUntil(() -> h.assertTrue(level.getEntity(id) != null, "He is not where he was unloaded"))
                .thenExecute(() -> {
                    h.assertTrue(carries((CompanionEntity) level.getEntity(id), Items.DIAMOND) == 3 && level.getEntity(id).chunkPosition().equals(now), "Not as he was unloaded");
                    level.getEntity(id).discard();
                    for (ChunkPos chunk : List.of(saved, now)) level.setChunkForced(chunk.x, chunk.z, false);
                })
                .thenSucceed();
    }

    /** What a game opening the world after a crash would read. */
    private static CompanionLastChunks onDisk(ServerLevel level) {
        IOUtilities.waitUntilIOWorkerComplete(); // Windows does not replace a file that is being read
        try {
            CompoundTag file = NbtIo.readCompressed(level.getServer().getWorldPath(LevelResource.ROOT).resolve("data/aicompanion_last_chunks.dat"), NbtAccounter.unlimitedHeap());
            return CompanionLastChunks.load(file.getCompound("data"), level.registryAccess());
        } catch (IOException e) {
            return new CompanionLastChunks(); // never written
        }
    }

    /** «Где ты?» while there is nowhere to put him: nobody saw him die. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void lostHeDoesNotSayHeIsDead(GameTestHelper h) {
        ServerPlayer owner = owner(h);
        CompanionMemorial memorial = CompanionMemorial.get(owner.server);
        CompoundTag memory = new CompoundTag();
        memory.putBoolean(CompanionLost.KEY, true);
        memorial.lost(owner.getUUID(), UUID.randomUUID(), memory, h.getLevel().getGameTime() + 100_000);
        String said = CompanionEvents.executeAction(owner, "where_going", "here", 1).message();
        memorial.returned(owner.getUUID());
        h.assertTrue(said.equals("Я пропал из мира, скоро вернусь к тебе."), "Lost: " + said);
        h.succeed();
    }

    /** The game tells a second copy of one entity within a world only: an older copy of him in the Nether is not let in either. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void anOlderCopyOfHimInAnotherWorldIsNotLetIn(GameTestHelper h) {
        ServerLevel level = h.getLevel(), nether = level.getServer().getLevel(Level.NETHER);
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(level), copy = AICompanionMod.COMPANION.get().create(nether);
        load(h, companion, UUID.randomUUID(), 14.5, 14.5);
        CompoundTag file = new CompoundTag();
        companion.saveWithoutId(file);
        copy.load(file);
        h.assertTrue(NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(copy, nether, true)).isCanceled(), "Two of him in two worlds");
        h.assertTrue(level.getEntity(companion.getUUID()) == companion && companion.isAlive(), "And he is gone himself");
        h.succeed();
    }

    /** He was in the world since it was opened and his chunk was unloaded with him: he is waited for, not counted as lost. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void unloadedHeIsNotLost(GameTestHelper h) {
        ServerPlayer owner = owner(h);
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(h.getLevel());
        CompoundTag data = owner.getPersistentData();
        data.putUUID(KEYS[0], companion.getUUID());
        data.putBoolean(KEYS[3], false);
        owner.tickCount = 1000; // in the game for long: nothing but his having been seen keeps him from being counted as lost
        load(h, companion, owner.getUUID(), 14.5, 14.5);
        h.startSequence()
                .thenExecuteAfter(25, () -> {
                    h.assertTrue(data.contains(KEYS[1]) && data.contains(KEYS[2]), "His place is not kept with chunk loading off");
                    companion.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                })
                .thenExecuteFor(65, () -> h.assertTrue(owned(h, owner) == null && companion.getUUID().equals(data.getUUID(KEYS[0])), "Replaced while he was unloaded"))
                .thenSucceed();
    }

    static int carries(CompanionEntity companion, Item item) {
        return companion.copyBag().stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** A floor of bedrock and a player on it, without the companion his login made at the world's spawn. */
    static ServerPlayer owner(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        for (CompanionEntity made = owned(h, owner); made != null; made = owned(h, owner)) made.discard();
        for (String key : KEYS) owner.getPersistentData().remove(key);
        Vec3 at = h.absoluteVec(new Vec3(16.5, 1, 16.5));
        owner.teleportTo(at.x, at.y, at.z);
        return owner;
    }

    static void load(GameTestHelper h, CompanionEntity companion, UUID owner, double x, double z) {
        companion.setOwnerId(owner);
        companion.setPos(h.absoluteVec(new Vec3(x, 1, z)));
        h.getLevel().addFreshEntity(companion);
    }

    static CompanionEntity owned(GameTestHelper h, ServerPlayer owner) {
        for (var level : h.getLevel().getServer().getAllLevels()) for (var entity : level.getAllEntities())
            if (entity instanceof CompanionEntity companion && companion.isAlive() && owner.getUUID().equals(companion.getOwnerId())) return companion;
        return null;
    }
}
