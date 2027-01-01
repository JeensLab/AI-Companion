package dev.aicompanion.entity;

import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.client.CompanionParkHold;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;

/** The integrated server checks the world both before the question and when the accepted work is dispatched. */
public final class CompanionActivityOffers {
    public static final int PLAYER_RANGE = 12;
    private static final String DISABLED = "aicompanion:activity_offers_disabled";
    private static final int WORK_RANGE = 32;
    private static final int CHEST_RANGE = 6;
    private static final String UNAVAILABLE = "Обстановка изменилась, это дело сейчас не начну.";

    /** One offered errand: its question, its plan step, and what that step needs and leaves in the world. */
    public enum Kind {
        WATER("Хочешь, схожу к колодцу и принесу воды?", new PlannedAction("fill_bucket", 0, 1, "minecraft:water_bucket")) {
            @Override
            List<PlannedAction> steps() {
                return List.of(action, new PlannedAction("give_items", 0, 1, "minecraft:water_bucket"));
            }

            @Override
            BlockPos target(ServerPlayer player, CompanionEntity owner) {
                return marker(player, "колодец");
            }

            @Override
            boolean available(BlockPos target, ServerPlayer player, CompanionEntity owner) {
                return withinWorkRange(owner, target) && target.equals(marker(player, "колодец"))
                        && owner.waterFill.canOffer(player.serverLevel(), target);
            }

            @Override
            void afterAccepted(CompanionEntity owner, BlockPos target) {
                owner.waterFill.limitOrderTo(target);
            }
        },
        HOME("Хочешь, отнесу накопанное в сундук дома?", new PlannedAction("store_items", 0, 1, "resources")) {
            @Override
            BlockPos target(ServerPlayer player, CompanionEntity owner) {
                return homeChest(player, owner);
            }

            @Override
            boolean available(BlockPos target, ServerPlayer player, CompanionEntity owner) {
                return withinWorkRange(owner, target) && nearHome(player, owner, target)
                        && owner.work.chests.canStoreResourcesAt(player.serverLevel(), target);
            }

            @Override
            void afterAccepted(CompanionEntity owner, BlockPos target) {
                owner.work.chests.limitStoreTo(target);
            }
        },
        HARVEST("Хочешь, соберу спелый урожай?", new PlannedAction("harvest_crops", 0, CompanionCrops.MAX_HARVEST, "any")) {
            @Override
            boolean available(BlockPos target, ServerPlayer player, CompanionEntity owner) {
                return hasRipeHarvest(owner, player.serverLevel(), player.blockPosition());
            }
        },
        TRADERS("Хочешь, схожу узнаю, что есть у торговцев?", new PlannedAction("scout_traders", 0, 1, "")) {
            @Override
            boolean available(BlockPos target, ServerPlayer player, CompanionEntity owner) {
                return CompanionScouting.nearby(player.serverLevel(), owner).stream()
                        .anyMatch(trader -> trader instanceof Villager && !trader.isSleeping());
            }
        },
        /** Offered after dark by CompanionHomeOffer alone, never picked among the errands; its question names the way. */
        LEAD_HOME("Проводить тебя домой?", CompanionHomeOffer.WALK) {
            @Override
            boolean auto() {
                return false;
            }

            @Override
            CompanionEntity owner(ServerPlayer player, UUID companion) {
                return CompanionHomeOffer.leader(player, companion);
            }

            @Override
            boolean available(BlockPos target, ServerPlayer player, CompanionEntity owner) {
                return target != null && target.equals(CompanionHomeOffer.home(owner));
            }
        };

        final String question;
        final PlannedAction action;

        Kind(String question, PlannedAction action) {
            this.question = question;
            this.action = action;
        }

        /** The plan steps of the errand in order. */
        List<PlannedAction> steps() {
            return List.of(action);
        }

        /** Where the errand is done, or null when it needs no place. */
        BlockPos target(ServerPlayer player, CompanionEntity owner) {
            return null;
        }

        /** Whether the errand is still possible at the target in the current world. */
        abstract boolean available(BlockPos target, ServerPlayer player, CompanionEntity owner);

        /** What the accepted errand narrows its work to. */
        void afterAccepted(CompanionEntity owner, BlockPos target) {
        }

        /** Whether the errand takes part in the ordinary choice; the way home is offered by night alone. */
        boolean auto() {
            return true;
        }

        /** The companion that would take the errand, if any. */
        CompanionEntity owner(ServerPlayer player, UUID companion) {
            return eligibleCompanion(player, companion);
        }
    }

    public record Offer(Kind kind, UUID companion, ResourceKey<Level> dimension, BlockPos target, long sampledAt, String question) {
        public Offer(Kind kind, UUID companion, ResourceKey<Level> dimension, BlockPos target, long sampledAt) {
            this(kind, companion, dimension, target, sampledAt, kind.question);
        }

        public List<PlannedAction> steps() {
            return kind.steps();
        }

        public CompanionActionResult start(ServerPlayer player, String trace) {
            ServerLevel level = player.serverLevel();
            long age = level.getGameTime() - sampledAt;
            CompanionEntity owner = kind.owner(player, companion);
            if (owner == null || !dimension.equals(level.dimension()) || age < 0 || age >= CompanionActivityOfferSession.ANSWER_TICKS
                    || !kind.available(target, player, owner)) return CompanionActionResult.blocked(UNAVAILABLE);
            PlannedAction action = kind.action;
            CompanionActionResult result = CompanionEvents.executeAction(player, action.type(), action.item(), action.count(), action.slot(), trace);
            if (result.status() == CompanionActionResult.Status.ACCEPTED) kind.afterAccepted(owner, target);
            return result;
        }
    }

    private CompanionActivityOffers() { }

    public static void setEnabled(ServerPlayer player, boolean enabled) {
        if (enabled) player.getPersistentData().remove(DISABLED);
        else player.getPersistentData().putBoolean(DISABLED, true);
    }

    public static Offer choose(ServerPlayer player, UUID companion, Kind last, RandomGenerator random) {
        CompanionEntity owner = eligibleCompanion(player, companion);
        if (owner == null) return null;
        ServerLevel level = player.serverLevel();
        var parked = CompanionParkHold.of(owner.batches().summaries());
        List<Offer> offers = new ArrayList<>(Kind.values().length);
        for (Kind kind : Kind.values()) {
            // The queue would hold such an errand until his smelt is collected, and by then the offer is out of date.
            if (!kind.auto() || kind == last || CompanionParkHold.held(kind.steps(), parked)) continue;
            BlockPos target = kind.target(player, owner);
            if (kind.available(target, player, owner))
                offers.add(new Offer(kind, companion, level.dimension(), target, level.getGameTime()));
        }
        return offers.isEmpty() ? null : offers.get(random.nextInt(offers.size()));
    }

    static boolean enabled(ServerPlayer player) { return !player.getPersistentData().getBoolean(DISABLED); }

    static CompanionEntity eligibleCompanion(ServerPlayer player, UUID companion) {
        if (!enabled(player)) return null;
        CompanionEntity owner = CompanionEvents.getOwnedCompanion(player);
        return owner != null && owner.getUUID().equals(companion) && free(player, owner, PLAYER_RANGE) ? owner : null;
    }

    /** By the player within {@code range}, with nothing to do and nothing to mind: the help with a tree asks the same. */
    static boolean free(ServerPlayer player, CompanionEntity owner, int range) {
        if (owner.level() != player.level()
                || !player.isAlive() || player.isSpectator() || player.isPassenger() || player.getHealth() <= 8 || player.hurtTime > 0
                || player.isOnFire() || player.isInLava() || owner.distanceToSqr(player) > range * range
                || !owner.isAlive() || owner.isSleeping() || owner.isPassenger() || !owner.canWorkNow()
                || !owner.sociallySafe() || owner.fighting() || owner.getTarget() != null
                || owner.hasActiveWorkOrder() || owner.isGatheringTask() || owner.isVisiblyBusy() || owner.isSelfRescuing()
                || owner.waterFill.fetchingForItself() || owner.deathTrip.active() || owner.parked.hasRest() || owner.campfire.active() || owner.newYear.active() || owner.breathBet.active()
                || owner.isProtecting() || owner.autonomy().running() || owner.goals().outstanding() || CompanionAgenda.working(player))
            return false;
        return player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, player.getBoundingBox().inflate(12),
                monster -> CompanionHostiles.observed(player, monster, 12)).isEmpty();
    }

    private static boolean hasRipeHarvest(CompanionEntity c, ServerLevel level, BlockPos center) {
        List<BlockPos> ripe = new ArrayList<>();
        CompanionFarming.crops(level, center, Math.min(c.getSearchRadius(), CompanionFarming.SCAN_RADIUS), null, ripe, null);
        for (BlockPos soil : ripe) {
            BlockPos crop = soil.above();
            if (!level.isLoaded(crop)) continue;
            Block block = level.getBlockState(crop).getBlock();
            Item produce = block == Blocks.WHEAT ? Items.WHEAT : block == Blocks.BEETROOTS ? Items.BEETROOT
                    : block == Blocks.MELON ? Items.MELON_SLICE : block.asItem();
            if (c.canStore(new ItemStack(produce))) return true;
        }
        return false;
    }

    private static BlockPos marker(ServerPlayer player, String name) {
        var markers = CompanionMarkers.get(player.serverLevel().getServer()).matching(player.getUUID(), name);
        return markers.size() == 1 && markers.getFirst().dimension().equals(player.level().dimension()) ? markers.getFirst().pos() : null;
    }

    private static BlockPos home(ServerPlayer player, CompanionEntity owner) {
        BlockPos marked = marker(player, "дом");
        if (marked != null) return marked;
        var home = owner.places.home();
        return home == null ? null : home.pos();
    }

    private static boolean nearHome(ServerPlayer player, CompanionEntity owner, BlockPos pos) {
        BlockPos home = home(player, owner);
        return home != null && pos.distSqr(home) <= CHEST_RANGE * CHEST_RANGE;
    }

    private static BlockPos homeChest(ServerPlayer player, CompanionEntity owner) {
        BlockPos home = home(player, owner);
        if (home == null || home.distSqr(owner.blockPosition()) > (WORK_RANGE + CHEST_RANGE) * (WORK_RANGE + CHEST_RANGE)) return null;
        ServerLevel level = player.serverLevel();
        return CompanionContainers.blockEntitiesNear(level, home, CHEST_RANGE).stream()
                .filter(pos -> withinWorkRange(owner, pos) && owner.work.chests.canStoreResourcesAt(level, pos))
                .min(Comparator.comparingDouble(home::distSqr)).orElse(null);
    }

    private static boolean withinWorkRange(CompanionEntity owner, BlockPos pos) {
        return pos != null && pos.distSqr(owner.blockPosition()) <= WORK_RANGE * WORK_RANGE;
    }
}
