package dev.aicompanion.entity;

import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.DreamWorkshop;
import dev.aicompanion.dream.Dreams;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A short, interruptible building shift. Only the chosen site survives a reload; the blocks are the progress. */
final class CompanionDreamWork {
    private final CompanionEntity owner;
    private final java.util.ArrayDeque<BlockPos> citySites = new java.util.ArrayDeque<>();
    private DreamProject project;
    private BlockPos base;
    private boolean climbing;
    private long retry, lastProgress;
    private int cursor;
    private boolean stoneInstead;
    private String supply;

    CompanionDreamWork(CompanionEntity owner) { this.owner = owner; }
    boolean busy() { return project != null; }

    boolean protectingHerd() {
        var player = owner.getOwnerPlayer();
        return player != null && Dreams.enabled(player) && Dreams.read(player).active() == DreamProject.RESERVE.dream;
    }

    void retryNow() { retry = 0; }

    // Do not repeat a failed logging trip for ordinary stock during the same cooldown.
    boolean waitingForWood(ServerPlayer player) {
        return "gather_wood".equals(supply) && player.level().getGameTime() < retry && Dreams.enabled(player);
    }

    // Keep digs out of the foundations without suspending other deeds.
    boolean protectsSite(ServerPlayer player) {
        if (!Dreams.enabled(player)) return false;
        var next = DreamProject.of(Dreams.read(player).active());
        if (next == null || Dreams.hasSite(player, next.dream)) return false;
        var site = DreamWorkshop.base(player, next);
        return site != null && site.distSqr(owner.autonomy().center()) <= 24 * 24;
    }

    java.util.function.Predicate<BlockPos> outsideReadingRoom() {
        var player = owner.getOwnerPlayer();
        if (player == null || !Dreams.enabled(player) || Dreams.read(player).active() != DreamProject.LIBRARY.dream)
            return pos -> true;
        var room = busy() ? base : DreamWorkshop.base(player, DreamProject.LIBRARY);
        return pos -> room == null || !roomCell(pos.getX() - room.getX(), pos.getZ() - room.getZ());
    }

    private static boolean roomCell(int x, int z) {
        return Math.abs(x) <= 3 && Math.abs(z) <= 2 || Math.abs(x) <= 1 && Math.abs(z) == 3;
    }

    void pause() {
        if (!busy()) return;
        if (climbing) owner.temporaryPillar.requestCleanup();
        if (!owner.work.isActive()) owner.getNavigation().stop();
        climbing = false;
        citySites.clear();
        project = null;
        base = null;
        cursor = 0;
    }

    void supplied(CompanionActionResult result) {
        var player = owner.getOwnerPlayer();
        if (!result.success() && player != null && Dreams.enabled(player)) {
            if ("gather_dirt".equals(supply)) stoneInstead = true;
            if ("gather_stone".equals(supply)) stoneInstead = false;
            var next = DreamProject.of(Dreams.read(player).active());
            if (next != null) DreamWorkshop.note(player, next, result.message());
        }
        retry = owner.level().getGameTime() + (result.success() || player == null ? 20 : Dreams.interval(player));
    }

    private boolean waitFor(ServerPlayer player, String note) {
        DreamWorkshop.note(player, project, note);
        retry = player.level().getGameTime() + Dreams.interval(player);
        pause();
        return false;
    }

    boolean start(ServerLevel level, ServerPlayer player) {
        if (!owner.autonomy().staysAtWork() || !Dreams.enabled(player) || level.getGameTime() < retry || level.dimension() != Level.OVERWORLD
                || !owner.onGround() || owner.isPassenger() || owner.isSleeping() || owner.gazeBusy()
                || CompanionAgenda.requestRunning(owner) || !owner.work.buildPlans.unfinished().isEmpty()) return false;
        var journal = Dreams.read(player);
        var next = DreamProject.of(journal.active());
        if (next == null || journal.gift() != null || Dreams.hasSite(player, next.dream)) return false;
        if (journal.fulfilled() && (owner.distanceToSqr(player) > 24 * 24 || player.getInventory().getFreeSlot() < 0)) return false;
        supply = null;
        project = next;
        base = DreamWorkshop.base(player, next);
        if (base == null) base = survey(level, next, owner.autonomy().center());
        lastProgress = level.getGameTime();
        if (base == null && !citySites.isEmpty()) return true;
        if (base == null) return noSite(player);
        if (!near(level, base)) return waitFor(player, "Вернёмся к моей стройке.");
        return true;
    }

    private boolean noSite(ServerPlayer player) {
        return waitFor(player, switch (project) {
            case RESERVE -> "Ищу ровный луг с травой и парой животных.";
            case KINGDOM -> "Поищу место у деревни, где живут двое взрослых жителей.";
            case CITY -> "Для города нужна свободная площадка с открытым небом.";
            case LIBRARY -> "Ищу ровную площадку для библиотеки.";
        });
    }

    private boolean near(ServerLevel level, BlockPos site) {
        int r = DreamWorkshop.plan(project).radius();
        return site.distSqr(owner.autonomy().center()) <= 24 * 24
                && level.hasChunksAt(site.offset(-r, 0, -r), site.offset(r, 0, r));
    }

    private BlockPos survey(ServerLevel level, DreamProject next, BlockPos anchor) {
        // An unreachable roof can spend the tick's pathfinding budget. Try level ground first for the scaffold.
        var slopes = new java.util.ArrayList<BlockPos>();
        // Search the loaded workplace only. Never clear a building, tree or hillside for a dream.
        if ((next == DreamProject.RESERVE || next == DreamProject.KINGDOM)
                && near(level, anchor) && fits(level, next, anchor)) return anchor;
        // A meadow may fit exactly between two slopes. Sampling only even offsets misses it.
        boolean meadow = next == DreamProject.RESERVE;
        int limit = meadow ? CompanionAutonomy.LEASH : 16;
        for (int step : meadow ? new int[]{1} : new int[]{4, 2}) {
            for (int r = meadow ? 1 : 4; r <= limit; r += step) for (int x = -r; x <= r; x += step) for (int z = -r; z <= r; z += step) {
                if (Math.max(Math.abs(x), Math.abs(z)) != r || step == 2 && x % 4 == 0 && z % 4 == 0) continue;
                var column = anchor.offset(x, 0, z);
                if (!near(level, column)) continue;
                int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        column.getX(), column.getZ());
                if (level.getBlockState(column.below()).isFaceSturdy(level, column.below(), Direction.UP)
                        && level.canSeeSky(column)) {
                    if (next == DreamProject.CITY) citySites.add(column);
                    else if (fits(level, next, column)) return column;
                }
                if (y == column.getY()) continue;
                var base = column.atY(y);
                if (Math.abs(y - anchor.getY()) > 5 || !level.canSeeSky(base)
                        || !level.getBlockState(base.below()).isFaceSturdy(level, base.below(), Direction.UP)) continue;
                if (next == DreamProject.CITY) slopes.add(base);
                else if (fits(level, next, base)) return base;
            }
        }
        if (next != DreamProject.CITY) return null;
        citySites.addAll(slopes);
        return nextCitySite(level);
    }

    private BlockPos nextCitySite(ServerLevel level) {
        while (!citySites.isEmpty()) {
            var site = citySites.getFirst();
            if (near(level, site) && level.canSeeSky(site) && fits(level, DreamProject.CITY, site)) {
                var route = owner.work.route;
                int before = route.busyAnswers();
                if (owner.blockPosition().equals(site) || route.toCells(java.util.Set.of(site)) != null) {
                    citySites.clear();
                    return site;
                }
                // Keep the unfinished search at the front instead of restarting at the first rejected site.
                if (route.busyAnswers() != before) return null;
            }
            citySites.removeFirst();
        }
        return null;
    }

    private boolean fits(ServerLevel level, DreamProject next, BlockPos base) {
        var plan = DreamWorkshop.plan(next);
        int r = plan.radius();
        if (owner.work.buildPlans.occupied(base.offset(-r, 0, -r), 2 * r + 1, 5, 2 * r + 1)) return false;
        var player = owner.getOwnerPlayer();
        if (next == DreamProject.RESERVE && player != null && plan.bounds(base).contains(player.position())) return false;
        var origin = DreamWorkshop.origin(next, base);
        if (level.isOutsideBuildHeight(origin.above(5))) return false;
        if (next == DreamProject.LIBRARY) {
            // Include the interior and both approaches, even where the plan places no blocks.
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                if (!roomCell(x, z)) continue;
                var cell = base.offset(x, 0, z);
                if (!empty(level, cell) || !level.isEmptyBlock(cell.above()) || !level.isEmptyBlock(cell.above(2))
                        || !level.getBlockState(cell.below()).isFaceSturdy(level, cell.below(), Direction.UP)) return false;
            }
        } else if (next == DreamProject.CITY) {
            if (!new CompanionStandCells(owner).stands(level, base, origin.getY() - base.getY() + 1)) return false;
        } else if (next == DreamProject.KINGDOM) {
            for (int z = -r; z < 2; z++) {
                var cell = base.offset(0, 0, z);
                if (!empty(level, cell) || !level.isEmptyBlock(cell.above())
                        || !level.getBlockState(cell.below()).isFaceSturdy(level, cell.below(), Direction.UP)) return false;
            }
        }
        for (var cell : plan.pieces()) {
            var pos = origin.offset(cell.offset());
            if (!level.getWorldBorder().isWithinBounds(pos) || !empty(level, pos)
                    || next != DreamProject.CITY && cell.offset().getY() == 0
                    && !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return false;
            // The owner can step aside. Do not commit to a shelf or a wall through a bystander.
            if (player != null && player.getBoundingBox().intersects(new AABB(pos))) return false;
            if (next == DreamProject.KINGDOM && cell.offset().getY() == 0
                    && !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), mob -> mob != owner).isEmpty()) return false;
        }
        return DreamWorkshop.suitable(level, next, origin);
    }

    private static boolean empty(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.isAir() || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS);
    }

    boolean tick(ServerLevel level, ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator() || player.level() != level || !Dreams.enabled(player)
                || !owner.autonomy().staysAtWork() || owner.goals().outstanding() || CompanionAgenda.suppressesDeeds(owner)
                || CompanionAgenda.requestRunning(owner) || owner.getTarget() != null || owner.isSleeping() || owner.isPassenger()
                || owner.work.isActive() || !owner.canCollectItems() || owner.isSelfRescuing() || !owner.isFollowing()
                || !climbing && owner.hasActiveWorkOrder() || owner.temporaryPillar.isRecovering()) {
            pause();
            return false;
        }
        long now = level.getGameTime();
        if (!climbing && now % 5 != 0) return true;
        if (now % 20 == 0 && (owner.autonomy().danger(level, player) != null || base != null && !near(level, base)
                || !owner.work.buildPlans.unfinished().isEmpty() || Dreams.hasSite(player, project.dream))) {
            pause();
            return false;
        }
        if (now - lastProgress > 20 * 40) return waitFor(player, "Не могу подойти к месту работы на этапе " + cursor + ". Попробую позже.");
        var journal = Dreams.read(player);
        if (journal.active() != project.dream || journal.gift() != null) { pause(); return false; }
        if (base == null) {
            base = nextCitySite(level);
            if (base == null) return !citySites.isEmpty() || noSite(player);
        }
        if (!climbing && cursor == 0) {
            var order = CompanionDreamSupplies.prepare(owner, level, project, base, journal.fulfilled());
            if (order != null) {
                DreamWorkshop.note(player, project, order.note());
                if (order.action().equals("wait")) {
                    if (!owner.hasCraftingTableNearby()) for (var table : owner.places.tables(false))
                        if (table.distSqr(owner.blockPosition()) <= 24 * 24 && level.getBlockState(table).is(Blocks.CRAFTING_TABLE))
                            return approach(table);
                    return waitFor(player, order.note());
                }
                if (order.action().equals("craft")) return true;
                pause();
                supply = stoneInstead && order.action().equals("gather_dirt") && CompanionPillarPlan.hasPickaxe(owner.temporaryPillar)
                        ? "gather_stone" : order.action();
                owner.autonomy().dreamSupply(player, supply, order.count());
                return true;
            }
            if (journal.fulfilled()) {
                // The finished gate can separate Oleg from the player. Walk around it before tossing the gift.
                double distance = owner.distanceToSqr(player);
                if (distance <= 24 * 24 && (distance > 12 || !owner.hasLineOfSight(player))) {
                    if (now % 20 == 0) owner.getNavigation().moveTo(player, 1);
                    return true;
                }
                pause();
                CompanionDreamGift.tick(owner);
                return true;
            }
            if (DreamWorkshop.base(player, project) == null) {
                DreamWorkshop.begin(player, project, base);
                if (owner.talksOnOwn()) owner.autonomySay("Хочу " + project.dream.wish() + ". Начну здесь, на " + base.toShortString() + ".", false);
            }
        }
        var origin = DreamWorkshop.origin(project, base);
        var pieces = DreamWorkshop.plan(project).pieces();
        while (cursor < pieces.size() && pieces.get(cursor).matches(level.getBlockState(origin.offset(pieces.get(cursor).offset())))) cursor++;
        if (cursor == pieces.size()) {
            if (climbing) { pause(); return true; }
            if (!DreamWorkshop.finish(player, project)) {
                var reason = DreamWorkshop.needs(level, project, origin);
                return waitFor(player, reason == null ? "Нужно поправить постройку." : reason);
            }
            pause();
            return true;
        }
        if (project == DreamProject.CITY) {
            if (!climbing && (!owner.blockPosition().equals(base) || owner.position().distanceToSqr(Vec3.atBottomCenterOf(base)) > .06))
                return approach(base);
            if (!climbing && !owner.onGround()) return true;
            climbing = true;
            var pillar = owner.temporaryPillar;
            var result = pillar.tickUp(origin.getY() - base.getY() + 1);
            if (result == CompanionPillar.Outcome.FAILED || !base.equals(pillar.foot()))
                return waitFor(player, "Попробую подняться к островам позже. " + pillar.failureReason());
            if (result != CompanionPillar.Outcome.READY) {
                if (owner.onGround() && owner.blockPosition().getY() > base.getY()) lastProgress = now;
                return true;
            }
            if (now % 5 != 0) return true;
        }
        var piece = pieces.get(cursor);
        var pos = origin.offset(piece.offset());
        if (project == DreamProject.RESERVE) {
            if (now % 20 == 0) DreamWorkshop.invitePair(level, base);
            if (border(pos) && !DreamWorkshop.herdInside(level, base)) {
                DreamWorkshop.note(player, project, "Оставлю проход открытым, пока животные не зайдут на луг.");
                return true;
            }
        }
        if (!empty(level, pos)) return waitFor(player, "На месте блока препятствие: " + pos.toShortString() + ".");
        if (!reachable(level, owner.getEyePosition(), pos) || owner.getBoundingBox().intersects(new AABB(pos))
                || project == DreamProject.RESERVE && border(pos) && !outside(owner.blockPosition())) {
            if (climbing) return waitFor(player, "Не достаю до края острова.");
            return vantage(level, pos);
        }
        var box = new AABB(pos);
        if (player.getBoundingBox().intersects(box))
            return waitFor(player, "Отойди на пару шагов, пожалуйста. Мне нужно поставить блок на " + pos.toShortString() + ".");
        if (!level.getEntitiesOfClass(LivingEntity.class, box).isEmpty()) return true;
        int slot = CompanionDreamSupplies.slot(owner, piece.state().getBlock().asItem());
        if (slot < 0) { pause(); return true; }
        var stack = owner.getItem(slot);
        var block = ((BlockItem) stack.getItem()).getBlock();
        var state = piece.state().is(block) ? piece.state() : block.defaultBlockState();
        state = Block.updateFromNeighbourShapes(state, level, pos);
        owner.getNavigation().stop();
        owner.getLookControl().setLookAt(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        if (!level.getWorldBorder().isWithinBounds(pos) || !piece.matches(state) || !state.canSurvive(level, pos)
                || !level.setBlockAndUpdate(pos, state)) return waitFor(player, "Здесь не получается поставить блок.");
        var used = owner.removeItem(slot, 1);
        owner.rememberPlaced(pos);
        owner.swing(InteractionHand.MAIN_HAND);
        owner.animateAction(1, pos, used);
        level.playSound(null, pos, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, .65f, 1);
        level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(owner, state));
        lastProgress = now;
        cursor++;
        DreamWorkshop.note(player, project, "Строю: " + cursor + " из " + pieces.size() + ".");
        return true;
    }

    private boolean border(BlockPos pos) {
        return Math.max(Math.abs(base.getX() - pos.getX()), Math.abs(base.getZ() - pos.getZ())) == 6;
    }

    private boolean outside(BlockPos pos) {
        return Math.max(Math.abs(base.getX() - pos.getX()), Math.abs(base.getZ() - pos.getZ())) > 6;
    }

    private boolean vantage(ServerLevel level, BlockPos target) {
        if (!owner.getNavigation().isDone() && owner.tickCount % 20 != 0) return true;
        // Approach the shelter along the edge. Cutting across the herd can pin him against a resting cow.
        if (project == DreamProject.RESERVE && cursor == 0 && owner.getBlockZ() < base.getZ() + 2) {
            int side = owner.getBlockX() < base.getX() ? -5 : 5;
            var corner = base.offset(side, 0, 5);
            if (CompanionMiningNavigation.standsAtCellBottom(owner, corner)) {
                var path = owner.work.route.toCells(java.util.Set.of(corner));
                if (path != null) {
                    owner.getNavigation().moveTo(path, .95);
                    return true;
                }
            }
        }
        var feet = new java.util.HashSet<BlockPos>();
        int slope = project == DreamProject.KINGDOM || project == DreamProject.RESERVE ? 1 : 0;
        for (int y = -slope; y <= slope; y++) for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            if (x == 0 && z == 0) continue;
            var pos = target.atY(base.getY()).offset(x, y, z);
            if (pos.equals(owner.blockPosition()) || !CompanionMiningNavigation.standsAtCellBottom(owner, pos)
                    || !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).expandTowards(0, 1, 0), e -> e != owner).isEmpty()) continue;
            if (project == DreamProject.RESERVE && border(target) && !outside(pos)) continue;
            if (reachable(level, Vec3.atBottomCenterOf(pos).add(0, owner.getEyeHeight(), 0), target)) feet.add(pos);
        }
        if (!feet.isEmpty()) {
            var path = owner.work.route.toCells(feet);
            if (path != null) owner.getNavigation().moveTo(path, .95);
        }
        return true;
    }

    private boolean reachable(ServerLevel level, Vec3 eye, BlockPos pos) {
        if (!climbing && project != DreamProject.KINGDOM) {
            var aim = pos.getCenter();
            if (eye.distanceToSqr(aim) > CompanionSight.REACH_SQR) return false;
            var hit = level.clip(new ClipContext(eye, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
            return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
        }
        // A bridge hides the lower half of the next floor block. A post hides the underside of its roof.
        for (double height : new double[]{.5, .99, .01}) {
            var aim = new Vec3(pos.getX() + .5, pos.getY() + height, pos.getZ() + .5);
            if (eye.distanceToSqr(aim) > CompanionSight.REACH_SQR) continue;
            var hit = level.clip(new ClipContext(eye, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) return true;
        }
        return false;
    }

    private boolean approach(BlockPos pos) {
        if (owner.position().distanceToSqr(Vec3.atBottomCenterOf(pos)) < 2.25) {
            owner.getNavigation().stop();
            owner.getMoveControl().setWantedPosition(pos.getX() + .5, pos.getY(), pos.getZ() + .5, .65);
            return true;
        }
        if (owner.getNavigation().isDone() || owner.tickCount % 20 == 0)
            owner.getNavigation().moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, .95);
        return true;
    }
}
