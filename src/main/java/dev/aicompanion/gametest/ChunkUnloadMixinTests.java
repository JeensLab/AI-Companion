package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.Queue;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChunkUnloadMixinTests {

    /**
     * Task 204, a vanilla 1.21.1 hang on exit: the unload task of a chunk taken back into use queued itself again for as long as a
     * generation held the chunk. On stop that loop has no time limit, and the generation waits for this very thread. The task is put
     * in as the game does it (the chunk released, then taken back) and run once by itself: the queue is the whole level's.
     */
    @SuppressWarnings("unchecked")
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void unloadTaskOfAChunkBackInUseIsDropped(GameTestHelper h) throws ReflectiveOperationException {
        ChunkMap map = h.getLevel().getChunkSource().chunkMap;
        long pos = new ChunkPos(h.absolutePos(new BlockPos(16, 1, 16))).toLong();
        var holder = (ChunkHolder) ((Long2ObjectLinkedOpenHashMap<ChunkHolder>) chunkMapField(map, "updatingChunkMap")).get(pos);
        var pending = (Long2ObjectLinkedOpenHashMap<ChunkHolder>) chunkMapField(map, "pendingUnloads");
        var queue = (Queue<Runnable>) chunkMapField(map, "unloadQueue");
        h.assertTrue(holder != null && holder.getSaveSyncFuture().isDone(), "The chunk of the arena is not loaded and saved");
        var schedule = ChunkMap.class.getDeclaredMethod("scheduleUnload", long.class, ChunkHolder.class);
        schedule.setAccessible(true);

        int queued = queue.size();
        pending.put(pos, holder);
        schedule.invoke(map, pos, holder);
        pending.remove(pos);
        h.assertTrue(queue.size() == queued + 1, "The unload task of a released chunk was not queued");
        Runnable task = queue.toArray(Runnable[]::new)[queued];
        queue.remove(task);
        holder.increaseGenerationRefCount();
        try {
            task.run();
            h.assertTrue(queue.size() == queued, "The unload task of a chunk back in use queued itself again");
        } finally {
            holder.decreaseGenerationRefCount();
        }
        h.succeed();
    }

    private static Object chunkMapField(ChunkMap map, String name) throws ReflectiveOperationException {
        var field = ChunkMap.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(map);
    }
}
