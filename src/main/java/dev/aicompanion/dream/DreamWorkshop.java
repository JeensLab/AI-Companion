package dev.aicompanion.dream;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** A separate, small project at his workplace. Never confirms or edits the player's construction board. */
public final class DreamWorkshop {
    private DreamWorkshop() { }

    public record Piece(BlockPos offset, BlockState state) {
        public boolean matches(BlockState actual) {
            if (state.is(Blocks.OAK_PLANKS)) return actual.is(BlockTags.PLANKS);
            if (state.is(Blocks.OAK_FENCE)) return actual.is(BlockTags.WOODEN_FENCES);
            if (state.is(Blocks.OAK_FENCE_GATE)) return actual.is(BlockTags.FENCE_GATES);
            return state.is(actual.getBlock());
        }
    }

    public record Design(int radius, List<Piece> pieces) {
        public AABB bounds(BlockPos center) {
            return new AABB(center).inflate(radius, 3, radius);
        }
    }

    static void timber(List<Piece> plan, int x, int y, int z) {
        plan.add(new Piece(new BlockPos(x, y, z), Blocks.OAK_PLANKS.defaultBlockState()));
    }

    private static Design design(DreamProject project) {
        List<Piece> pieces = new ArrayList<>();
        int radius = switch (project) {
            case LIBRARY -> DreamReadingRoom.plan(pieces);
            case CITY -> DreamClouds.plan(pieces);
            case RESERVE -> DreamMeadow.plan(pieces);
            case KINGDOM -> DreamFort.plan(pieces);
        };
        return new Design(radius, List.copyOf(pieces));
    }

    private static final java.util.Map<DreamProject, Design> DESIGNS = new java.util.EnumMap<>(DreamProject.class);

    public static Design plan(DreamProject project) {
        return DESIGNS.computeIfAbsent(project, DreamWorkshop::design);
    }

    private static String key(DreamProject project) { return "aicompanion:workshop_" + project.dream.id(); }

    public static BlockPos base(ServerPlayer player, DreamProject project) {
        var data = player.getPersistentData().getCompound(key(project));
        return player.level().dimension().location().toString().equals(data.getString("dimension"))
                && data.contains("base") ? BlockPos.of(data.getLong("base")) : null;
    }

    public static void begin(ServerPlayer player, DreamProject project, BlockPos base) {
        var data = new CompoundTag();
        data.putLong("base", base.asLong());
        data.putString("dimension", player.level().dimension().location().toString());
        player.getPersistentData().put(key(project), data);
    }

    public static BlockPos origin(DreamProject project, BlockPos base) {
        return project == DreamProject.CITY ? base.atY(Math.max(200, base.getY() + 5)) : base;
    }

    public static String needs(ServerLevel level, DreamProject project, BlockPos origin) {
        return switch (project) {
            case LIBRARY -> null;
            case CITY -> DreamClouds.check(level, origin);
            case RESERVE -> DreamMeadow.check(level, origin);
            case KINGDOM -> DreamFort.check(level, origin);
        };
    }

    public static boolean suitable(ServerLevel level, DreamProject project, BlockPos origin) {
        return project == DreamProject.RESERVE ? DreamMeadow.suitable(level, origin) : needs(level, project, origin) == null;
    }

    public static boolean herdInside(ServerLevel level, BlockPos origin) { return DreamMeadow.check(level, origin) == null; }

    public static void invitePair(ServerLevel level, BlockPos origin) { DreamMeadow.invitePair(level, origin); }

    public static boolean finish(ServerPlayer player, DreamProject project) {
        var journal = Dreams.read(player);
        BlockPos base = base(player, project);
        if (!Dreams.enabled(player) || base == null || journal.active() != project.dream || journal.fulfilled()) return false;
        ServerLevel level = player.serverLevel();
        BlockPos origin = origin(project, base);
        int r = plan(project).radius();
        if (plan(project).pieces().isEmpty() || !level.hasChunksAt(origin.offset(-r, 0, -r), origin.offset(r, 0, r))) return false;
        for (var piece : plan(project).pieces()) if (!piece.matches(level.getBlockState(origin.offset(piece.offset())))) return false;
        if (needs(level, project, origin) != null || !journal.finish(project.dream)) return false;
        player.getPersistentData().getCompound(key(project)).putBoolean("carved", true);
        Dreams.save(player, journal);
        return true;
    }

    public static boolean finished(ServerPlayer player, DreamProject project) {
        return player.getPersistentData().getCompound(key(project)).getBoolean("carved");
    }

    static boolean sheltered(ServerPlayer player, BlockPos pos) {
        BlockPos base = base(player, DreamProject.RESERVE);
        return base != null && plan(DreamProject.RESERVE).bounds(base).contains(pos.getCenter());
    }

    public static void note(ServerPlayer player, DreamProject project, String line) {
        var data = player.getPersistentData();
        data.putString("aicompanion:dream_note", line);
        data.putString("aicompanion:dream_note_for", project.dream.id());
    }

    static String report(ServerPlayer player, DreamProject project) {
        var data = player.getPersistentData();
        if (!project.dream.id().equals(data.getString("aicompanion:dream_note_for"))) return null;
        var base = base(player, project);
        return data.getString("aicompanion:dream_note") + (base == null ? "" : " Место: " + origin(project, base).toShortString() + ".");
    }
}
