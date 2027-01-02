package dev.aicompanion.entity;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * A crystal of the End no arrow of his is for (issue 388): a column of his own blocks up beside its pillar, and one blow of a player's
 * reach from two blocks under the crystal. The bedrock it stands on is then between its middle and every point of his body, so the blast
 * costs him the game's least one health. Shooting stays first ({@link CompanionEndCrystals}); of a caged one he breaks the one bar his
 * blow goes through, with a pickaxe and the cages' switch on.
 * <p>
 * The dragon is what kills here: its head hits for 10 a block round it, its wings for 5 and push some eleven blocks to a side
 * (EnderDragon.aiStep), and either throws him off. Circling, it keeps to a ring of radius 60 round pillars at 42, out of his reach; a
 * strafe at the player or its way down to the portal crosses them at no time that can be told ahead (the real End: one climb of five is
 * hit). The towers stand 13 to 41 over the island, and a fall from most of them kills. So he goes up a high one as a player does, with a
 * water bucket in his bag for the fall ({@link CompanionWaterBucket}), and stays up with the dragon about: the way down is as long as the
 * way up, and it passes within thirty blocks every round. With no bucket only a column a head's blow and the fall would leave him alive
 * from, and with the dragon near he comes down.
 * <p>
 * What the last column cost him he makes up as a player does (issue 468): a pickaxe from the wood and stone in his bag when his is worn
 * out, and the End's stone from the ground round him when the blocks no longer reach.
 */
final class CompanionCrystalBlow {
    /** His feet are this far under the crystal's: the top of his body below the face of the bedrock the blast starts on. */
    private static final int UNDER = 2;
    /** His column is looked for this many cells round the crystal: the widest pillar a blow gets past has its corner cell here. */
    private static final int AROUND = 3;
    /** A blow's reach (isWithinMeleeAttackRange), and what a column keeps of it to spare: he is not steered to the middle to a hair. */
    private static final double REACH = 3, SPARE = .1;
    /** Columns raised at one crystal, each at another cell, and ticks at it in all. */
    private static final int TRIES = 3, LONGEST = 20 * 150, DRAGON_LOOK = 10;
    /** This far off where he found no way to a column's foot, or this much later (ticks), there may be one. */
    private static final int OFF_THE_PLACE = 16, LATER = 20 * 30;
    /** Farther than this from a column's foot he walks up to it first, in legs: the column's own search does not reach across the island. */
    private static final int BESIDE = 16;
    /** Thrown off within this many ticks of a blow, it was no fault of the column's. */
    private static final int STRUCK = 100;
    /** He waits for the dragon to be away or his wounds to heal this long (ticks) before he says what would help. */
    private static final int WAIT = 20 * 60;
    /**
     * A dragon nearer than the first to the top of the column: no climb is begun; nearer than the second, he comes down. The gap keeps
     * one pass from sending him up and down. Its blows reach some eleven blocks, and it flies some ten a second.
     */
    private static final double DRAGON_FAR = 48, DRAGON_NEAR = 28;
    /** Its head's blow (EnderDragon.hurt), and what is to be left of him after it and the fall. */
    private static final float HEAD_BLOW = 10, SPARE_HEALTH = 2;
    /** The stone a pickaxe takes, off the blocks for the column; and how far round him, and from his eyes, he digs for more. */
    private static final int PICKAXE_STONE = 3, DIG_ROUND = 3;
    private static final double DIG_REACH = 4;
    private static final int CRAFT_AGAIN = 20 * 5;
    /** The longest he waits on the way out of a hole (CompanionRecovery starts after some seconds of standing), and how often before a block is laid. */
    private static final int OUT_LONGEST = 20 * 30, OUTS = 3;

    private final CompanionEntity c;
    private final CompanionBlockBreaking breaking;
    private boolean on = true;
    private EndCrystal crystal;
    /** The cell of his column's top, and the one he strikes from: the same but at a tower too wide for that. */
    private BlockPos cell, stand;
    /** He has stepped off his column into the tower. */
    private boolean aside;
    /** The block of the End's stone he is digging for his column. */
    private BlockPos quarry;
    /** The answers of the look at tick {@link #lookedAt}: whether a pickaxe can be made, and the stone round him. */
    private int lookedAt = -1;
    private Boolean crafts;
    private List<BlockPos> around;
    /** A pickaxe did not come of the bag (no cell for the bench): not tried again before this tick. */
    private int noCraftUntil;
    private int worked, rise, waitsSince = -1;
    /** Where he began to dig about here: the layer under his feet there is the lowest he takes. */
    private BlockPos dugFrom;
    /** Since when he is on the way out of a hole (-1: he is not), the rescue count then, and the times at it. */
    private int outSince = -1, outRun, outs;
    private boolean raising, forWantOfArrows, toldAway, toldClimb;
    private final Map<UUID, Integer> tries = new HashMap<>();
    /** Columns he could not so much as begin, by where he stood then: no try at the crystal, and tried again from elsewhere. */
    private final Map<BlockPos, From> noWay = new HashMap<>();
    private record From(BlockPos at, int tick) { }
    /** A column's cell, the blocks it takes, and where he strikes from: there, or a cell or two on, dug into the tower's edge. */
    private record Foot(BlockPos at, int rise, BlockPos stand) { }

    CompanionCrystalBlow(CompanionEntity c) { this.c = c; breaking = new CompanionBlockBreaking(c); }

    /** Whether he may still be at this work: «жди» and «охраняй» end it, and so do the switches. */
    boolean allowed() { return on && c.buildWay() && c.following; }

    /** At a crystal now. */
    boolean working() { return crystal != null && crystal.isAlive(); }
    EndCrystal crystal() { return crystal; }
    /** He took it up with no arrow to shoot: with arrows again, shooting comes first. */
    boolean forWantOfArrows() { return forWantOfArrows; }
    /** The column standing is his own way to a crystal, and no order of the player runs beside it. */
    boolean climbing() { return working() && raising && !c.gatheringLogs && !c.gatheringDirt && !c.work.isActive() && !c.temporaryPillar.isRecovering(); }

    /** Takes the nearest of these he can break by hand now; false when there is none. */
    boolean take(ServerLevel level, List<EndCrystal> open) {
        // Off the ground (thrown off, in his own water) no way would be found from there.
        if (!allowed() || c.temporaryPillar.isActive() || !c.onGround()) return false;
        for (EndCrystal one : open.stream().sorted(Comparator.comparingDouble(c::distanceToSqr)).toList()) {
            Foot foot = column(level, one);
            if (!ready(level, one, foot) || !sound(level, foot) || dragonBy(level, foot.at(), DRAGON_FAR)) continue;
            // For the blocks he has to dig, or for the bars.
            boolean needs = foot.rise() > carried() ? !digs() : !CompanionPillarPlan.hasPickaxe(c.temporaryPillar) && cageShut(level, one);
            if (needs && !makePickaxe(level)) continue;
            crystal = one;
            cell = foot.at();
            stand = foot.stand();
            rise = foot.rise();
            worked = 0;
            forWantOfArrows = !c.archery.armed();
            event("end_crystal_by_hand", "");
            return true;
        }
        return false;
    }

    /** True the first time in a fight: the word that he climbs is said once, however often he has to begin again. */
    boolean firstClimb() {
        boolean first = !toldClimb;
        toldClimb = true;
        return first;
    }

    /** One of these he could break once the dragon is away, his wounds are better or he is where a way leads to it (off the platform the End begins on): nothing to leave to the player yet. */
    boolean waits(ServerLevel level, List<EndCrystal> open) {
        if (!hopes(level, open)) return false;
        if (waitsSince < 0) waitsSince = c.tickCount;
        return c.tickCount - waitsSince < WAIT;
    }

    /** The same however long it takes: he goes on trying. His bucket's water still to be scooped up is no bucket he lacks. */
    boolean hopes(ServerLevel level, List<EndCrystal> open) {
        return allowed() && (c.waterBucket.hasPools() || shutOut() || open.stream().anyMatch(one -> {
            Foot foot = column(level, one);
            return ready(level, one, foot) && (!sound(level, foot) || dragonBy(level, foot.at(), DRAGON_FAR));
        }));
    }

    /** Only his health keeps him from these: there are columns to climb, and none he is sound enough for. */
    boolean hurts(ServerLevel level, List<EndCrystal> open) {
        if (!allowed()) return false;
        List<Foot> feet = open.stream().flatMap(one -> {
            Foot foot = column(level, one);
            return ready(level, one, foot) ? Stream.of(foot) : Stream.empty();
        }).toList();
        return !feet.isEmpty() && feet.stream().noneMatch(foot -> sound(level, foot));
    }

    /** Whether there is a column to one of these that his blocks are enough for, for the answer to an order. */
    boolean could(ServerLevel level, List<EndCrystal> open) {
        return on && c.buildWay() && open.stream().anyMatch(one -> ready(level, one, column(level, one)));
    }

    /**
     * He has the blocks this column takes, or can have them now: a pickaxe he makes, and the End's stone round him with room for it.
     * The bars of a caged one take a pickaxe however low it is.
     */
    private boolean ready(ServerLevel level, EndCrystal one, Foot foot) {
        if (foot == null) return false;
        boolean pickaxe = CompanionPillarPlan.hasPickaxe(c.temporaryPillar), bars = !pickaxe && c.endCrystals.cage.shut(level, one);
        if (foot.rise() <= carried() && !bars) return true;
        if (!pickaxe && !canMakePickaxe(level)) return false;
        int missing = foot.rise() - (pickaxe ? carried() : blocks() - PICKAXE_STONE);
        return missing <= 0 || (digs() || canMakePickaxe(level)) && room() && stonesBy(level, foot) >= missing;
    }

    /** A pickaxe of his own for the End's stone, in his hand or not: one he carries for the player is none. */
    private boolean ownPickaxe() { return CompanionTools.bestToolForBlock(c, Blocks.END_STONE.defaultBlockState()).isCorrectToolForDrops(Blocks.END_STONE.defaultBlockState()); }

    /** What he would strike the End's stone with gets him the block: with the tools switch off, only what is in his hand. */
    private boolean digs() {
        return c.rightToolForBlock() ? ownPickaxe() : c.getMainHandItem().isCorrectToolForDrops(Blocks.END_STONE.defaultBlockState());
    }

    private boolean room() { return c.canStoreDrops(List.of(new ItemStack(Items.END_STONE))); }

    /** No pickaxe of his own, and the bag makes one. Worked out once a look: it is asked of every crystal. */
    boolean canMakePickaxe(ServerLevel level) {
        look();
        if (crafts == null) {
            // As CompanionTools.craft, which takes up no tool without wood in the bag.
            crafts = c.tickCount >= noCraftUntil && !ownPickaxe() && (CompanionTools.count(c, ItemTags.LOGS) > 0 || CompanionTools.count(c, ItemTags.PLANKS) > 0);
            if (crafts) {
                boolean bench = c.hasCraftingTableNearby();
                crafts = CompanionCrafting.plan(level, c.companionInventory, "minecraft:stone_pickaxe", 1, bench).success()
                        || CompanionCrafting.plan(level, c.companionInventory, "minecraft:wooden_pickaxe", 1, bench).success();
            }
        }
        return crafts;
    }

    /** At a bench of his own set down for it, if none is by: the last one he knows is a dimension away or out of the fight's reach. */
    private boolean makePickaxe(ServerLevel level) {
        if (!canMakePickaxe(level)) return false;
        boolean allowed = c.newBenchAllowed;
        c.allowNewBench(true);
        try {
            boolean made = CompanionTools.craft(c, "pickaxe", Blocks.END_STONE.defaultBlockState(), ItemTags.PICKAXES);
            // Till then he asks for one like with nothing to make it of.
            if (!made) noCraftUntil = c.tickCount + CRAFT_AGAIN;
            return made;
        } finally { c.allowNewBench(allowed); lookedAt = -1; }
    }

    private void look() {
        if (lookedAt == c.tickCount) return;
        lookedAt = c.tickCount;
        crafts = null;
        around = null;
    }

    /**
     * Whether he may dig this block for a column: the End's stone, seen and within reach, the top of the ground with nothing on it
     * and more under it, nobody standing there, not under his own feet, and no player's.
     */
    private boolean diggable(ServerLevel level, BlockPos at, Predicate<BlockPos> theirs) {
        BlockPos feet = c.blockPosition();
        if (!level.getBlockState(at).is(Blocks.END_STONE) || at.getX() == feet.getX() && at.getZ() == feet.getZ()
                // A torch, dust or a rail on it would go with it.
                || !level.getBlockState(at.above()).isAir() || clear(level, at.below()) || theirs.test(at)
                || c.getEyePosition().distanceToSqr(Vec3.atCenterOf(at)) > DIG_REACH * DIG_REACH
                || !level.getEntitiesOfClass(Player.class, new AABB(at.above())).isEmpty()) return false;
        var seen = level.clip(new ClipContext(c.getEyePosition(), Vec3.atCenterOf(at), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c));
        return seen.getType() == HitResult.Type.MISS || seen.getBlockPos().equals(at);
    }

    private static boolean byFoot(BlockPos at, BlockPos column) { return Math.abs(at.getX() - column.getX()) <= 1 && Math.abs(at.getZ() - column.getZ()) <= 1; }

    /** The blocks round him he may dig, looked for once a look. */
    private List<BlockPos> stones(ServerLevel level) {
        look();
        if (around == null) {
            Predicate<BlockPos> theirs = CompanionPlayerBuilds.get(level.getServer()).anyonesPlaced(level);
            BlockPos feet = c.blockPosition();
            around = new ArrayList<>();
            for (BlockPos at : BlockPos.betweenClosed(feet.offset(-DIG_ROUND, -1, -DIG_ROUND), feet.offset(DIG_ROUND, 1, DIG_ROUND)))
                if (diggable(level, at, theirs)) around.add(at.immutable());
        }
        return around;
    }

    /**
     * The lowest ground he may dig. Each layer dug is a new «top» round him, and with no floor to it he dug himself a pit twelve deep
     * (the live End, 02.01): it is the ground he began on, kept while he is about there and no higher.
     */
    private int floor() {
        BlockPos feet = c.blockPosition();
        if (dugFrom == null || !dugFrom.closerThan(feet, OFF_THE_PLACE) || feet.getY() > dugFrom.getY() + 1) return feet.getY() - 1;
        return dugFrom.getY() - 1;
    }

    /** Not by the foot of the column to {@code top}, and not under the floor. */
    private boolean forColumn(BlockPos at, BlockPos top) { return !byFoot(at, top) && at.getY() >= floor(); }

    /** As many of the stones round him as that column leaves him. */
    private int stonesBy(ServerLevel level, Foot foot) { return (int) stones(level).stream().filter(at -> forColumn(at, foot.at())).count(); }

    /** One more block of the End's stone for the column, its drop picked up like any harvest. False when there is none to dig or to keep. */
    private boolean gather(ServerLevel level) {
        // The last one's drop first: PickupLootGoal takes his legs for it.
        if (quarry != null && !level.getBlockState(quarry).is(Blocks.END_STONE) && c.loot.pendingNear(quarry, 2)) return true;
        if (!room()) return false;
        // Bare hands, or a sword, get nothing of it.
        if (!digs() && !makePickaxe(level)) return false;
        // Asked of the chosen one before every blow: he or the player may have stepped onto it. Another is looked for only then.
        if (quarry == null || !diggable(level, quarry, CompanionPlayerBuilds.get(level.getServer()).anyonesPlaced(level))) {
            lookedAt = -1;
            if (floor() == c.blockPosition().getY() - 1) dugFrom = c.blockPosition();
            quarry = stones(level).stream().filter(at -> forColumn(at, cell))
                    .min(Comparator.comparingDouble(at -> c.distanceToSqr(Vec3.atCenterOf(at)))).orElse(null);
            breaking.reset();
            if (quarry == null) return false;
        }
        c.getNavigation().stop();
        c.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(quarry));
        BlockState state = level.getBlockState(quarry);
        c.takeToolForBlock(state);
        ItemStack tool = c.getMainHandItem();
        if (!tool.isCorrectToolForDrops(state)) return false;
        if (!breaking.tick(level, quarry)) return true;
        var drops = CompanionTools.drops(state, level, quarry, null, c, tool);
        if (level.destroyBlock(quarry, false, c)) {
            CompanionTools.wearOnBreak(tool, level, state, quarry, c);
            c.dropHarvest(quarry, drops);
        }
        breaking.reset();
        c.putToolAway();
        return true;
    }

    /** «А дашь кирку…», «…ещё блоки на столб: 5…», «…ведро воды…»: only what he lacks for the nearest to enough of these, or nothing. */
    String wants(ServerLevel level, List<EndCrystal> open) {
        if (!allowed()) return "";
        int least = Integer.MAX_VALUE;
        Foot lowest = null;
        for (EndCrystal one : open) {
            Foot foot = column(level, one);
            if (foot != null && !ready(level, one, foot) && foot.rise() < least) {
                least = foot.rise();
                lowest = foot;
            }
        }
        if (least == Integer.MAX_VALUE) {
            if (!caught(level) && open.stream().anyMatch(one -> column(level, one, c.temporaryPillar.waySpan()) != null)) return "А дашь ведро воды — залезу и на высокие: сорвусь, так на воду.";
            // The widest tower: no cell beside it is within a blow (the live End, 02.01: a bow was all he asked for).
            if (cutsObsidian() || open.stream().noneMatch(one -> column(level, one, c.temporaryPillar.waySpan(), true) != null)) return "";
            int dry = caught(level) ? c.temporaryPillar.waySpan() : highest(c.getMaxHealth());
            return "А дашь алмазную кирку" + (open.stream().anyMatch(one -> column(level, one, dry, true) != null) ? "" : " и ведро воды") + " — врежусь в край широкой башни и разобью вплотную.";
        }
        boolean pickaxe = CompanionPillarPlan.hasPickaxe(c.temporaryPillar);
        // The stone is by him and the pickaxe at hand: only the room for it is lacking.
        if (!room() && (digs() || canMakePickaxe(level)) && stonesBy(level, lowest) > 0) return "Сумка полна — камень Края на столб положить некуда. Освободи место, накопаю и залезу.";
        // With no pickaxe only dirt counts as carried: the stone in his bag is enough the moment he has one.
        int missing = least - (pickaxe ? carried() : blocks());
        if (missing <= 0) return "А дашь кирку — залезу и разобью вплотную.";
        return "А дашь " + (pickaxe ? "ещё " : "кирку и ") + "блоки на столб: " + missing + " (камень Края сойдёт) — разобью вплотную.";
    }

    /** All in his hands and bag that would go under his feet with a pickaxe at hand. */
    private int blocks() {
        int count = 0;
        List<ItemStack> held = new ArrayList<>(List.of(c.getMainHandItem(), c.getOffhandItem()));
        for (int slot = 0; slot < c.getContainerSize(); slot++) held.add(c.getItem(slot));
        for (ItemStack stack : held)
            if (stack.getItem() instanceof BlockItem item && (CompanionPillarPlan.isSoilBlock(item.getBlock()) || item.getBlock() == Blocks.END_STONE)) count += stack.getCount();
        return count;
    }

    /**
     * The cell his feet are to be in: two under the crystal, within a blow of it, over ground, clear all the way up, and no higher than
     * he would live through a fall from. The farthest from the crystal of those, the pillar the more between; then the nearest to him.
     * Null with a pillar too wide or too high, one tried enough, or one in iron bars he is not to break. At the widest tower of all no
     * cell beside it is within a blow: there he digs one or two blocks into its edge from the top of his column, with a pickaxe that takes obsidian.
     */
    private Foot column(ServerLevel level, EndCrystal one) { return column(level, one, caught(level) ? c.temporaryPillar.waySpan() : highest(c.getMaxHealth())); }

    private Foot column(ServerLevel level, EndCrystal one, int highest) { return column(level, one, highest, cutsObsidian()); }

    /** A pickaxe of his that takes the towers' obsidian. */
    private boolean cutsObsidian() { return CompanionTools.bestToolForBlock(c, Blocks.OBSIDIAN.defaultBlockState()).isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState()); }

    /** With {@code cuts} also the columns that end with a step dug into the tower's edge. */
    private Foot column(ServerLevel level, EndCrystal one, int highest, boolean cuts) {
        int tried = tries.getOrDefault(one.getUUID(), 0);
        if (tried >= TRIES || !c.endCrystals.cage.on() && CompanionCrystalCage.caged(level, one)) return null;
        BlockPos under = one.blockPosition().below(UNDER);
        AABB box = one.getBoundingBox();
        List<Foot> feet = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(under.offset(-AROUND, 0, -AROUND), under.offset(AROUND, 0, AROUND))) {
            if (away(box, at) > REACH - SPARE) continue;
            add(level, feet, at.immutable(), at.immutable(), highest);
        }
        if (feet.isEmpty() && cuts) {
            Predicate<BlockPos> tower = tower(level);
            for (BlockPos at : BlockPos.betweenClosed(under.offset(-AROUND, 0, -AROUND), under.offset(AROUND, 0, AROUND))) {
                if (away(box, at) > REACH - SPARE || !tower.test(at)) continue;
                for (Direction way : Direction.Plane.HORIZONTAL) {
                    BlockPos next = at.relative(way);
                    add(level, feet, tower.test(next) ? next.relative(way) : next, at.immutable(), highest);
                }
            }
        }
        feet.sort(Comparator.<Foot>comparingDouble(foot -> -away(box, foot.stand())).thenComparingDouble(foot -> c.distanceToSqr(foot.at().getBottomCenter())));
        return feet.isEmpty() ? null : feet.get(tried % feet.size());
    }

    private void add(ServerLevel level, List<Foot> feet, BlockPos at, BlockPos stand, int highest) {
        From from = noWay.get(at);
        if (from != null && fresh(from)) return;
        int height = height(level, at, highest);
        if (height > 0) feet.add(new Foot(at, height, stand));
    }

    /** He is still about where he found no way, and not long after. */
    private boolean fresh(From from) { return c.tickCount - from.tick() < LATER && c.blockPosition().closerThan(from.at(), OFF_THE_PLACE); }

    /** A block of the tower's top, nothing over it, and no player's: his to dig. */
    private static Predicate<BlockPos> tower(ServerLevel level) {
        Predicate<BlockPos> theirs = CompanionPlayerBuilds.get(level.getServer()).anyonesPlaced(level);
        return pos -> level.getBlockState(pos).is(Blocks.OBSIDIAN) && clear(level, pos.above()) && !theirs.test(pos);
    }

    private double away(AABB box, BlockPos feet) { return Math.sqrt(box.distanceToSqr(feet.getBottomCenter().add(0, c.getEyeHeight(), 0))); }

    /** The blocks a column takes to have him stand in this cell, or -1: no ground within {@code most} of them, or something in the way. */
    private static int height(ServerLevel level, BlockPos feet, int most) {
        if (!clear(level, feet) || !clear(level, feet.above())) return -1;
        BlockPos.MutableBlockPos floor = feet.below().mutable();
        for (int height = 0; height <= most; height++, floor.move(0, -1, 0))
            if (!clear(level, floor)) return level.getFluidState(floor).isEmpty() ? height : -1;
        return -1;
    }

    private boolean cageShut(ServerLevel level, EndCrystal one) { return c.endCrystals.cage.shut(level, one); }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        return level.getFluidState(pos).isEmpty() && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** Health for the fight, and enough of it for this column. */
    private boolean sound(ServerLevel level, Foot foot) {
        return c.getHealth() >= Math.min(c.getMaxHealth(), CompanionDragonBlade.RESUME_HEALTH) && lives(level, foot.rise());
    }

    /** Thrown off a column of this height now, he lives. */
    private boolean lives(ServerLevel level, int rise) { return rise <= highest(c.getHealth()) || caught(level) && c.getHealth() >= CompanionDragonBlade.MIN_HEALTH; }

    /** His water bucket takes the fall off any tower (a boat not: it needs even ground, and two of sixteen fights ended in his death): he comes down at some two blocks a tick, and reaches the ground for it from nearly three over it. */
    private boolean caught(ServerLevel level) { return c.waterBucket.hasBucketFor(level); }

    /** The highest column a head's blow through his armour and the fall off it (its height less three) leave him alive from. */
    private int highest(float health) {
        float blow = CombatRules.getDamageAfterAbsorb(c, HEAD_BLOW, c.damageSources().mobAttack(c), c.getArmorValue(), (float) c.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        return (int) Math.floor(health - blow - SPARE_HEALTH) + 3;
    }

    /** The blocks for this column: with the End's stone, which no other column of his takes. */
    private int carried() { return c.temporaryPillar.soilCarriedUnder(); }

    private static boolean dragonBy(ServerLevel level, BlockPos top, double range) {
        for (EnderDragon dragon : level.getDragons()) if (dragon.isAlive() && dragon.distanceToSqr(Vec3.atBottomCenterOf(top)) < range * range) return true;
        return false;
    }

    /** True once the crystal is broken. With {@code held} (someone of his own is by it) he stands on his column and waits. */
    boolean tick(ServerLevel level, boolean held) {
        if (c.temporaryPillar.isRecovering()) return false;
        // Waiting on top for one of his own to step away costs the crystal nothing.
        if (!c.dragonBreath.ram.on() && !(held && c.temporaryPillar.onTop()) && ++worked > LONGEST) { failed("time"); return false; }
        // By the clock, not by the work counted. Neither is a failed try: he goes up again once it is away, or he is better.
        if (c.tickCount % DRAGON_LOOK == 0) {
            if (!caught(level) && dragonBy(level, cell, DRAGON_NEAR)) {
                if (!toldAway) { toldAway = true; c.endCrystals.say("Дракон рядом — слезаю, пережду."); }
                event("end_crystal_by_hand_dragon", "");
                release();
                return false;
            }
            if (!lives(level, rise)) {
                event("end_crystal_by_hand_hurt", "");
                release();
                return false;
            }
        }
        BlockPos foot = cell.below(rise);
        if (outSince >= 0) {
            // Till the rescue has had its turn, or he is up.
            if (c.recovery.begun() == outRun && c.tickCount - outSince < OUT_LONGEST && below(foot)) { climbOut(foot); return false; }
            outSince = -1;
        }
        if (!raising && !c.blockPosition().closerThan(foot, BESIDE)) {
            CompanionTravel.Step step = c.work.route.legs(foot, BESIDE - 2);
            if (step == CompanionTravel.Step.WALKING) return false;
            c.travel().reset();
            if (step != CompanionTravel.Step.NEAR) {
                if (climbOut(foot)) return false;
                // Nor to another column of this crystal's.
                for (BlockPos other : BlockPos.betweenClosed(cell.offset(-2 * AROUND, 0, -2 * AROUND), cell.offset(2 * AROUND, 0, 2 * AROUND))) noWay.put(other.immutable(), new From(c.blockPosition(), c.tickCount));
                event("end_crystal_by_hand_no_way", "legs");
                release();
                return false;
            }
        }
        if (!raising && rise > carried()) {
            if (gather(level)) waitsSince = -1;
            else {
                // A full bag is no fault of the place.
                if (room()) noWay.put(cell, new From(c.blockPosition(), c.tickCount));
                event("end_crystal_by_hand_no_way", "blocks");
                release();
            }
            return false;
        }
        // The time at the crystal is counted from the column, not from the digging for it.
        if (quarry != null) { quarry = null; worked = 0; }
        raising = true;
        if (aside && c.getY() < cell.getY() - .5) { release(); return false; }
        CompanionPillar.Outcome outcome = aside ? CompanionPillar.Outcome.READY : c.temporaryPillar.tickUnder(cell, c.temporaryPillar.waySpan());
        if (outcome == CompanionPillar.Outcome.FAILED) {
            // No block laid: no way to its foot from here. Another cell, or the same from another place.
            if (c.temporaryPillar.supportCount() == 0) {
                if (below(foot)) {
                    raising = false;
                    if (climbOut(foot)) return false;
                }
                noWay.put(cell, new From(c.blockPosition(), c.tickCount));
                event("end_crystal_by_hand_no_way", c.temporaryPillar.failureReason());
                release();
            } else failed(c.temporaryPillar.failureReason());
            return false;
        }
        // A block up, or at the top: the way was there after all, and the waiting for one is over.
        if (c.temporaryPillar.supportCount() > 0 || outcome == CompanionPillar.Outcome.READY) { waitsSince = -1; outs = 0; }
        if (outcome != CompanionPillar.Outcome.READY) return false;
        c.getNavigation().stop();
        if (!stand.equals(cell) && !steppedIn(level)) return false;
        c.lookAt(EntityAnchorArgument.Anchor.EYES, crystal.getBoundingBox().getCenter());
        if (held) return false;
        AABB box = crystal.getBoundingBox();
        Vec3 eye = c.getEyePosition(), nearest = new Vec3(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY), Math.clamp(eye.z, box.minZ, box.maxZ));
        // No blow through a block, as a player's: the line from his eyes to the nearest of it. The bar of a cage in it comes out first.
        var hit = level.clip(new ClipContext(eye, nearest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c));
        if (hit.getType() != HitResult.Type.MISS && level.getBlockState(hit.getBlockPos()).is(Blocks.IRON_BARS)) {
            if (CompanionCrystalCage.theirs(level, hit.getBlockPos())) { changed(); return false; }
            if (c.endCrystals.cage.on()) { dig(level, hit.getBlockPos()); return false; }
        }
        if (c.equipment.hasMeleeWeapon() && !CompanionEquipment.isMelee(c.getMainHandItem())) { c.equipment.takeMelee(); return false; }
        if (box.distanceToSqr(eye) > REACH * REACH) { failed("reach"); return false; }
        if (hit.getType() != HitResult.Type.MISS) { failed("blocked"); return false; }
        // The game's own measure of what of him the blast sees: not struck unless none of him.
        Vec3 blast = crystal.position();
        if (Explosion.getSeenPercent(blast, c) > 0) { failed("exposed"); return false; }
        event("end_crystal_struck", "");
        c.doHurtTarget(crystal);
        release();
        return true;
    }

    /** Lower than a step under the ground his column stands on. */
    private boolean below(BlockPos foot) { return c.blockPosition().getY() < foot.getY() - 1; }

    /**
     * No way to the column from down in a hole, with blocks in the bag: out first, by the rescue any walk of his has (a block under
     * his feet, a step cut), which takes a way he means and stands for. False: not in a hole, or he has tried enough.
     */
    private boolean climbOut(BlockPos foot) {
        if (outSince < 0) {
            if (outs >= OUTS || !below(foot) || c.recovery.blocksCarried() == 0) return false;
            outs++;
            outSince = c.tickCount;
            outRun = c.recovery.begun();
            event("end_crystal_by_hand_climbs_out", "");
        }
        c.getNavigation().stop();
        return true;
    }

    /** Where he means to get while he waits in a hole ({@link #climbOut}), for the rescue of a walk (CompanionEntity.recoveryDestination); null otherwise. */
    BlockPos wayOutTo() {
        return outSince >= 0 && allowed() && c.tickCount - outSince < OUT_LONGEST ? cell.below(rise) : null;
    }

    /**
     * From his column's top into the tower's edge: the blocks on the way out one by one, then along them. True once he stands there. Only the
     * tower's own obsidian comes out: anything else is new since the way was chosen (a player's), and he goes down and takes another side.
     */
    private boolean steppedIn(ServerLevel level) {
        Direction way = Direction.getNearest(stand.getX() - cell.getX(), 0, stand.getZ() - cell.getZ());
        for (BlockPos pos = cell.relative(way); !aside; pos = pos.relative(way)) {
            if (!clear(level, pos)) {
                if (tower(level).test(pos)) { dig(level, pos); return false; }
                changed();
                return false;
            }
            if (pos.equals(stand)) aside = true;
        }
        Vec3 there = stand.getBottomCenter();
        if (c.position().distanceToSqr(there) < .04 && c.onGround()) return true;
        c.getMoveControl().setWantedPosition(there.x, there.y, there.z, .6);
        return false;
    }

    /** Something not his to break stands in the way from this column: down, and up at another side. */
    private void changed() {
        noWay.put(cell, new From(c.blockPosition(), c.tickCount));
        failed("changed");
    }

    private void dig(ServerLevel level, BlockPos bar) {
        BlockState state = level.getBlockState(bar);
        c.takeToolForBlock(state);
        if (!breaking.tick(level, bar)) return;
        ItemStack tool = c.getMainHandItem();
        if (level.destroyBlock(bar, tool.isCorrectToolForDrops(state), c)) CompanionTools.wearOnBreak(tool, level, state, bar, c);
        breaking.reset();
        c.putToolAway();
    }

    private void failed(String why) {
        // The dragon's doing, not the column's: the same one again.
        if (c.getLastHurtByMob() == null || c.tickCount - c.getLastHurtByMobTimestamp() > STRUCK) tries.merge(crystal.getUUID(), 1, Integer::sum);
        event("end_crystal_by_hand_failed", why);
        release();
    }

    /** Leaves the crystal: his column comes down with him. */
    void release() {
        if (crystal == null) return;
        crystal = null;
        quarry = null;
        c.travel().reset();
        outSince = -1;
        if (breaking.busy()) { breaking.reset(); c.putToolAway(); }
        c.temporaryPillar.aside = aside;
        aside = false;
        if (raising && c.temporaryPillar.isActive() && !c.temporaryPillar.isRecovering()) c.temporaryPillar.requestCleanup();
        raising = false;
    }

    /** The fight's look leaves the work: into the journal with why (the live End, 02.01: a column came down with no line of it). */
    void drop() {
        if (crystal != null) event("end_crystal_by_hand_dropped", !crystal.isAlive() ? "crystal_gone" : !allowed() ? "not_allowed"
                // As after /data on him, which loads him anew.
                : c.temporaryPillar.isRecovering() ? "column_taken_down" : c.inventoryViewers > 0 ? "inventory"
                : c.hasActiveWorkOrder() && !climbing() ? "work_order" : forWantOfArrows && c.archery.armed() ? "arrows" : "fight");
        release();
    }

    /** He found no way to a column from about here, and not long ago. */
    boolean shutOut() { return noWay.values().stream().anyMatch(this::fresh); }

    /** The player's order: every crystal is tried anew. */
    void ordered() { tries.clear(); noWay.clear(); outs = 0; }

    /** The fight is over. */
    void newFight() { release(); tries.clear(); noWay.clear(); dugFrom = null; outs = 0; toldAway = toldClimb = false; waitsSince = -1; }

    /** The player's switch, sent by the client like the others. */
    void setOn(boolean on) { this.on = on; }

    private void event(String name, String why) {
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), name, "crystal", crystal.blockPosition().toShortString(), "from", c.blockPosition().toShortString(),
                "column", cell.toShortString(), "ticks", worked, "health", c.getHealth(), "reason", why);
    }

    String state() { return crystal == null ? "-" : crystal.blockPosition().toShortString() + " at " + cell.toShortString() + " " + worked + " tries " + tries + " column " + c.temporaryPillar.supportCount() + " " + c.temporaryPillar.failureReason(); }
}
