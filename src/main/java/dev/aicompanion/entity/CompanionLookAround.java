package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The tail of a search that found nothing: how far it looked and what he sees instead. Only what a ray from his eyes hits is
 * named, so a sand bed under the grass or gravel behind a wall is never told of. Asked once, when the refusal is made.
 */
public final class CompanionLookAround {
    /** Also how the spoken line knows such an answer, to say it whole. */
    public static final String SEARCHED = " Искал в радиусе ";
    /** Blocks a ray goes: enough for what stands about him, a few hundred rays of it cost next to nothing once. */
    private static final int FAR = 48, TURNS = 36, NAMED = 3;
    /** Degrees down from level (negative is up). */
    private static final float[] PITCHES = {-20, -8, 0, 6, 14, 35};

    private CompanionLookAround() { }

    /** The message as it is, unless it says nothing about him was found («Рядом не вижу …», «Рядом не нашёл …»). */
    public static String told(CompanionEntity c, String item, String message) {
        if (!(c.level() instanceof ServerLevel level) || !message.startsWith("Рядом ")
                || !message.contains("не вижу") && !message.contains("не нашёл")) return message;
        int radius = c.getSearchRadius();
        String seen = seen(c, level, item);
        return message + SEARCHED + radius + (radius % 10 == 1 && radius % 100 != 11 ? " блока" : " блоков")
                + (seen.isEmpty() ? "." : ", видел: " + seen + ".");
    }

    /** The report without the tail: a reason is told apart by its own words, not by what he saw around («видел: камень»). */
    public static String without(String report) {
        return report.replaceAll(SEARCHED + "[^.\\n]*\\.", "");
    }

    /** The kinds of ground and growth his rays hit most; never the kind of the thing sought. */
    private static String seen(CompanionEntity c, ServerLevel level, String item) {
        var id = item == null ? null : ResourceLocation.tryParse(item);
        var wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        Set<String> sought = wanted == null ? Set.of() : kindsOf(level, wanted);
        Map<String, Integer> hits = new LinkedHashMap<>();
        Vec3 eye = c.getEyePosition();
        for (float pitch : PITCHES) for (int turn = 0; turn < TURNS; turn++) {
            Vec3 way = Vec3.directionFromRotation(pitch, turn * 360F / TURNS);
            int far = Math.min(FAR, c.getSearchRadius());
            // A ray must not load or generate the world.
            while (far > 0 && !loaded(level, eye.add(way.scale(far)))) far -= 16;
            if (far <= 0) continue;
            var hit = level.clip(new ClipContext(eye, eye.add(way.scale(far)), ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, c));
            if (hit.getType() == HitResult.Type.MISS) continue;
            BlockState state = level.getBlockState(hit.getBlockPos());
            String name = kind(state);
            if (name != null && !sought.contains(name)) hits.merge(name, 1, Integer::sum);
        }
        return hits.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(NAMED)
                .map(Map.Entry::getKey).collect(Collectors.joining(", "));
    }

    /** What the thing and its sources are called in this list: «не вижу лавы … видел: лава» is never said. */
    private static Set<String> kindsOf(ServerLevel level, Item wanted) {
        Set<String> names = new HashSet<>();
        for (var source : CompanionPickable.gathered(level, wanted)) names.add(kind(source.block().defaultBlockState()));
        if (wanted instanceof BlockItem placed) names.add(kind(placed.getBlock().defaultBlockState()));
        if (wanted instanceof BucketItem bucket) names.add(kind(bucket.content.defaultFluidState().createLegacyBlock()));
        return names;
    }

    private static boolean loaded(ServerLevel level, Vec3 at) { return level.hasChunk((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4); }

    private static String kind(BlockState state) {
        if (state.getFluidState().is(FluidTags.WATER)) return "вода";
        if (state.getFluidState().is(FluidTags.LAVA)) return "лава";
        if (state.is(BlockTags.SAND)) return "песок";
        if (state.is(Blocks.GRAVEL)) return "гравий";
        if (state.is(Blocks.CLAY)) return "глина";
        if (state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)) return "снег";
        if (state.is(BlockTags.ICE)) return "лёд";
        if (state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)) return "деревья";
        return state.is(BlockTags.BASE_STONE_OVERWORLD) ? "камень" : null;
    }
}
