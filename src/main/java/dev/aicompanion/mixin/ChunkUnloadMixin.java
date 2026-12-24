package dev.aicompanion.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla 1.21.1: the unload task of a chunk taken back into use queues itself again for as long as a generation holds the chunk.
 * On stop that loop has no time limit and the generation waits for this very thread, so the server never exits. Such a task has
 * nothing to unload: the chunk gets a new one when it is released again.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkUnloadMixin {
    @Shadow @Final private Long2ObjectLinkedOpenHashMap<ChunkHolder> pendingUnloads;

    // require = 0: a mod that rewrites ChunkMap may have no such method, and the game still has to start.
    @Inject(method = "scheduleUnload", at = @At("HEAD"), cancellable = true, require = 0)
    private void aicompanion$dropTaskOfChunkBackInUse(long pos, ChunkHolder holder, CallbackInfo info) {
        if (pendingUnloads.get(pos) != holder) info.cancel();
    }
}
