package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where a building of the catalogue goes is chosen by the player, with a ghost on his own screen: the order tells him the building,
 * its size and what it takes, and then waits (as the work itself, so a stop, another order or a world change end it like any work)
 * until he confirms a corner and a turn or cancels. Nothing is placed, dug or gathered before. The mod is singleplayer only, so the
 * client calls these methods on the integrated server's thread; everything it sends is treated as untrusted all the same.
 */
public final class CompanionBuildPlacement {
    /** How far from the player a building may be set down: the ghost follows the crosshair up to 64 blocks, and a building is up to a dozen wide. */
    public static final int MAX_DISTANCE = 96;
    /** A placement nobody confirms is dropped after two minutes. */
    public static final int TIMEOUT_TICKS = 20 * 120;
    /** The end of an order dropped while it waited for its place (given up, or another building chosen): nothing was done, the client does not say it. */
    public static final String DROPPED = "Место не выбрано: заказ снят, ничего не тронуто.";
    public static final String PAUSED = "Стройка на паузе.";
    /** The end of an order nobody placed in time. */
    static final String TIMED_OUT = "строить не буду. Ничего не тронул.";
    /** A report of an order for a building that ended before its place was set: such an order is not kept among the tasks done. */
    public static boolean neverBegan(String report) { return report != null && (report.contains(DROPPED) || report.contains(TIMED_OUT)); }
    /** The client says it is there (CompanionPreferences.sync, every 40 ticks); one that has not for this long is taken to be gone. */
    private static final int CLIENT_SEEN_TICKS = 200;
    private static final Map<UUID, Integer> CLIENTS = new ConcurrentHashMap<>();

    /** One block of the building relative to its lowest corner (both halves of a door or a bed), for the ghost. */
    public record Block(BlockPos rel, BlockState state) { }
    public record Preview(String name, int sizeX, int sizeY, int sizeZ, List<Block> blocks) {
        /** Visual coverage only. An obstruction can hide a ghost without counting as a supplied material. */
        public boolean refreshHidden(Level level, BlockPos corner, Set<BlockPos> replacements, Set<BlockPos> hidden) {
            boolean changed = false;
            var pos = new BlockPos.MutableBlockPos();
            for (var block : blocks) {
                var rel = block.rel();
                pos.setWithOffset(corner, rel);
                if (!level.hasChunkAt(pos)) continue;
                var actual = level.getBlockState(pos);
                boolean covered = replacements.contains(rel) || actual.is(block.state().getBlock())
                        || !actual.isAir() && !actual.canBeReplaced();
                changed |= covered ? hidden.add(rel) : hidden.remove(rel);
            }
            return changed;
        }
    }
    /**
     * A building with the place the player set for it in the window, as the order carries it: «name@x,y,z,turn». Only the client's own
     * order has it (the plan codec lets no such name through from the model), and the server checks the place again when the order begins.
     */
    public record Site(String name, BlockPos corner, int rotation) {
        boolean contains(BlockPos pos) { return intersects(pos, 1, 1, 1); }

        boolean intersects(BlockPos pos, int width, int height, int depth) {
            int x = pos.getX() - corner.getX(), y = pos.getY() - corner.getY(), z = pos.getZ() - corner.getZ();
            if (x <= -width || y <= -height || z <= -depth) return false;
            var building = CompanionVillageBuildings.find(name);
            boolean turn = rotation % 2 != 0;
            return building != null && y < building.height() && x < (turn ? building.depth() : building.width())
                    && z < (turn ? building.width() : building.depth());
        }

        public String item() { return name + "@" + corner.getX() + "," + corner.getY() + "," + corner.getZ() + "," + rotation; }
        /** The name alone, for what is said and shown. */
        public static String nameOf(String item) { return item == null || item.indexOf('@') < 0 ? item : item.substring(0, item.indexOf('@')); }
        public static Site parse(String item) {
            if (item == null || item.indexOf('@') < 0) return null;
            String[] parts = item.substring(item.indexOf('@') + 1).split(",");
            try {
                int turn = parts.length == 4 ? Integer.parseInt(parts[3].trim()) : -1;
                if (turn < 0 || turn >= Rotation.values().length) return null;
                return new Site(nameOf(item), new BlockPos(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[2].trim())), turn);
            } catch (NumberFormatException error) { return null; }
        }
    }
    /**
     * The answer to the player's Enter: the reason the building cannot go there, else whether the client is to make the order (false: the
     * order that waited took the place) and whether that order will wait for a work of his that is under way.
     */
    public record Settled(String why, boolean order, boolean queued, CompanionFoundation.Proposal foundation) {
        Settled(String why) { this(why, false, false); }
        Settled(String why, boolean order, boolean queued) { this(why, order, queued, null); }
    }

    public record FoundationOrder(long workId, String refusal) {
        FoundationOrder(String refusal) { this(0, refusal); }
    }

    private CompanionBuildPlacement() { }

    /** The player's client can show a ghost: a building he orders by name waits for the place he sets. Without it (a server order, a test) the companion chooses the site. */
    public static void clientReady(ServerPlayer player) { CLIENTS.put(player.getUUID(), player.server.getTickCount()); }
    private static boolean hasClient(ServerPlayer player) {
        Integer seen = CLIENTS.get(player.getUUID());
        // A tick count from before a restart of the server is no sign of a client.
        return seen != null && player.server.getTickCount() - seen >= 0 && player.server.getTickCount() - seen <= CLIENT_SEEN_TICKS;
    }

    /**
     * A fresh order for a building. With the place the player set in the window ({@code site}) it is set down there at once; without one,
     * or when it can stand there no longer, and with a client to place it, he says the one short line about it (after {@code note}) and waits.
     */
    static void ask(CompanionEntity owner, CompanionHouse house, String note, Site site) {
        ServerPlayer player = owner.getOwnerPlayer();
        if (house.sited() || !(owner.level() instanceof ServerLevel level)) return;
        var read = CompanionTemplates.load(level, house.building(), Rotation.NONE);
        if (read == null) return;
        if (site != null) {
            String why = house.place(level, site.corner(), Rotation.values()[site.rotation()], true);
            if (why == null) {
                house.takeDropNote();
                if (player != null) player.sendSystemMessage(Component.literal(owner.getName().getString() + ": " + CompanionBuildSummary.of(level, owner, house.building(), read).line()));
                return;
            }
            note += "На выбранном месте строить уже нельзя: " + why + " Выбери место заново. ";
        }
        if (player == null || !hasClient(player)) return;
        // An unfinished building an old order left is not dropped yet: it is dropped when the place is set.
        String text = (house.waitingNote().isEmpty() ? note : house.waitingNote()) + CompanionBuildSummary.of(level, owner, house.building(), read).line();
        house.awaitPlacement(level.getGameTime() + TIMEOUT_TICKS, text);
        player.sendSystemMessage(Component.literal(owner.getName().getString() + ": " + text));
    }

    /** What the building {@code name} of the catalogue takes, for the window of buildings; null when there is no such building, no companion, or the template cannot be read. */
    public static CompanionBuildSummary.Summary summary(ServerPlayer player, String name) {
        CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
        var building = CompanionVillageBuildings.find(name);
        if (companion == null || building == null || !(companion.level() instanceof ServerLevel level)) return null;
        var read = CompanionTemplates.load(level, building, Rotation.NONE);
        return read == null ? null : CompanionBuildSummary.of(level, companion, building, read);
    }

    /**
     * The player's Enter on a ghost: the building {@code name} at {@code corner}, turned. The ghost itself is no order (looking at buildings
     * touches nothing he does), so this is where one begins. An order that already waits for this very building takes the place (confirm).
     * Otherwise the place is checked as confirm checks it, without touching any work; if it is good, a different building's order that waits
     * is dropped quietly, and the client makes the order with the place in it ({@link Site#item()}), which takes its turn in the queue.
     */
    public static Settled settle(ServerPlayer player, String name, int rotation, BlockPos corner) {
        CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
        var building = CompanionVillageBuildings.find(name);
        if (companion == null) return new Settled("Меня сейчас нет в мире.");
        if (building == null) return new Settled("Такой постройки я не знаю.");
        CompanionHouse waits = companion.work.awaitingHouse();
        if (waits != null && waits.building().equals(building)) {
            String why = confirm(player, name, rotation, corner);
            if (why == null) companion.work.buildPlans.confirm(waits.siteId());
            return settlement(player, companion, building, rotation, corner, why);
        }
        var probe = new CompanionHouse(companion, true);
        probe.building = building;
        String why = placeNew(player, companion, probe, rotation, corner);
        if (why != null) return settlement(player, companion, building, rotation, corner, why);
        if (waits != null) drop(companion, waits);
        companion.work.buildPlans.confirm(new Site(building.name(), corner.immutable(), rotation));
        return new Settled(null, true, waits == null && companion.hasActiveWorkOrder());
    }

    private static Settled settlement(ServerPlayer player, CompanionEntity companion, CompanionVillageBuildings.Building building,
                                      int turn, BlockPos corner, String why) {
        if (why == null || !why.startsWith("Здесь строить нельзя: ") || !companion.work.foundation.enabled()
                || "мостик".equals(building.kind())) return new Settled(why);
        ServerLevel level = player.serverLevel();
        var read = CompanionTemplates.load(level, building, Rotation.values()[turn]);
        if (read == null) return new Settled(why);
        for (int offset : new int[]{0, -1, 1, -2, 2, 3, 4, 5, 6}) {
            var floor = corner.above(offset);
            var house = new Site(building.name(), floor.above(), turn);
            var plan = new CompanionFoundation.Plan(floor, read.sizeX(), read.sizeZ(), CompanionFoundation.Material.DIRT);
            if (!validFoundationHouse(level, companion, plan, house, read)) continue;
            if (companion.work.foundation.survey(level, plan, CompanionFoundation.headroom(read.sizeY())).refusal() != null) continue;
            return new Settled("Здесь нужна ровная площадка. Выбери «Фундамент» в стройке.",
                    false, false, new CompanionFoundation.Proposal(plan, house));
        }
        return new Settled(why);
    }

    private static boolean validFoundationHouse(ServerLevel level, CompanionEntity owner, CompanionFoundation.Plan plan,
                                                Site house, CompanionTemplates.Loaded read) {
        if (!plan.corner().above().equals(house.corner()) || plan.width() != read.sizeX() || plan.depth() != read.sizeZ()
                || owner.work.buildPlans.overlaps(level, house.corner(), read)) return false;
        var check = new CompanionSiteClearing(owner, owner.work.templateHouse);
        check.use(read);
        return check.assessFoundation(level, house.corner(), check.playerSites(level), Set.of(), true) >= 0;
    }

    public static void setFoundationEnabled(CompanionEntity companion, boolean enabled) { companion.work.foundation.enabled(enabled); }

    private record FoundationSite(CompanionEntity owner, int headroom, CompanionFoundation.Survey survey, String refusal) {
        FoundationSite(String refusal) { this(null, 0, null, refusal); }
    }

    /** The new confirmed site releases a house order still waiting for a corner, so the foundation can take its turn in the queue. */
    public static String prepareFoundation(ServerPlayer player, CompanionFoundation.Plan plan, Site house) {
        var checked = checkFoundation(player, plan, house);
        if (checked.refusal() != null) return checked.refusal();
        var waiting = checked.owner().work.awaitingHouse();
        if (waiting != null) drop(checked.owner(), waiting);
        return null;
    }

    public static FoundationOrder startFoundation(ServerPlayer player, CompanionFoundation.Plan plan, Site house) {
        var checked = checkFoundation(player, plan, house);
        if (checked.refusal() != null) return new FoundationOrder(checked.refusal());
        var companion = checked.owner();
        var waiting = companion.work.awaitingHouse();
        if (companion.fighting() || companion.isSelfRescuing()
                || companion.hasActiveWorkOrder() && (waiting == null || house == null || !waiting.building().name().equals(house.name())))
            return new FoundationOrder("Я сейчас занят. Подтверди фундамент, когда освобожусь.");
        if (waiting != null) drop(companion, waiting);
        return new FoundationOrder(companion.work.foundation.start(player.serverLevel(), plan, checked.headroom(), checked.survey()), null);
    }

    private static FoundationSite checkFoundation(ServerPlayer player, CompanionFoundation.Plan plan, Site house) {
        var companion = CompanionEvents.getOwnedCompanion(player);
        if (companion == null || companion.level() != player.level()) return new FoundationSite("Меня сейчас нет в этом мире.");
        if (!companion.work.foundation.enabled()) return new FoundationSite("Фундаменты выключены в настройках стройки.");
        if (plan == null || !plan.valid() || plan.corner().distSqr(player.blockPosition()) > (double) MAX_DISTANCE * MAX_DISTANCE)
            return new FoundationSite("Размер или место фундамента вне доступной области.");
        var level = player.serverLevel();
        int headroom = CompanionFoundation.headroom(0);
        if (house != null) {
            var building = CompanionVillageBuildings.find(house.name());
            if (building == null || house.rotation() < 0 || house.rotation() >= Rotation.values().length)
                return new FoundationSite("Не удалось прочитать чертёж над фундаментом.");
            var read = CompanionTemplates.load(level, building, Rotation.values()[house.rotation()]);
            if (read == null || !validFoundationHouse(level, companion, plan, house, read))
                return new FoundationSite("Для дома на этом фундаменте не осталось прохода или места.");
            headroom = CompanionFoundation.headroom(read.sizeY());
        }
        var survey = companion.work.foundation.survey(level, plan, headroom);
        return new FoundationSite(companion, headroom, survey, survey.refusal());
    }

    public static CompanionActionResult foundationResult(ServerPlayer player, long id) {
        var owner = CompanionEvents.getOwnedCompanion(player);
        return owner == null || owner.level() != player.level()
                ? CompanionActionResult.cancelled("Не могу проверить работу: меня нет рядом.") : owner.workResult(id);
    }

    /** An order that waits for its place ends without one: its end is {@link #DROPPED}, not «work interrupted». */
    private static void drop(CompanionEntity companion, CompanionHouse house) {
        house.stopReason = DROPPED;
        companion.stopGatheringForPlayer();
        // Given up: «дострой» does not ask for the place again (an unfinished building the order was to replace is his to finish).
        house.forgetPlacement();
    }

    private static CompanionHouse pending(ServerPlayer player) {
        CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
        return companion == null ? null : companion.work.awaitingHouse();
    }

    /** The building the player's order waits to have placed, or null (the client asks, to open and to close its ghost). */
    public static String pendingName(ServerPlayer player) {
        CompanionHouse house = pending(player);
        return house == null ? null : house.building().name();
    }

    /** Compare the complete site, since several copies of the same building can be in the queue. */
    public static Site activeSite(ServerPlayer player) {
        CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
        if (companion == null || companion.level() != player.level()) return null;
        CompanionHouse house = companion.work.building();
        return house == null || !house.sited() ? null : house.siteId();
    }

    /** Inspect the unbuilt steps without advancing the live house's gathering limit. */
    public static List<CompanionBuildSummary.Row> remaining(ServerPlayer player, Site site) {
        CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
        if (companion == null || companion.level() != player.level()) return null;
        CompanionHouse house = companion.work.building();
        if (house != null && site.equals(activeSite(player)) && !house.steps.isEmpty()) {
            var needs = house.order.remainingMaterials();
            var brings = house.materials.plan(player.serverLevel(), needs).lacking().keySet();
            return companion.work.buildPlans.rows(site, needs, brings);
        }
        var summary = summary(player, site.name());
        return summary == null ? null : summary.rows();
    }

    /** The ground under what the crosshair of the ghost rests on: a floor is sunk into it, and snow and grass (a tall one is two cells) lie above it. */
    public static BlockPos aimed(BlockGetter level, BlockPos hit) {
        for (int cells = 0; cells < 2 && level.getBlockState(hit).canBeReplaced() && level.getFluidState(hit).isEmpty(); cells++) hit = hit.below();
        return hit;
    }

    /** The building of the catalogue turned {@code rotation} quarter-turns clockwise, for the ghost; null for a name not in the catalogue or a turn that is none. */
    public static Preview preview(ServerLevel level, String name, int rotation) {
        var building = CompanionVillageBuildings.find(name);
        if (building == null || rotation < 0 || rotation >= Rotation.values().length) return null;
        var read = CompanionTemplates.load(level, building, Rotation.values()[rotation]);
        if (read == null) return null;
        List<Block> blocks = new ArrayList<>();
        for (var cell : read.cells()) {
            blocks.add(new Block(cell.rel(), cell.state()));
            if (cell.state().getBlock() instanceof DoorBlock) blocks.add(new Block(cell.rel().above(), cell.state().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)));
            else if (cell.state().getBlock() instanceof BedBlock)
                blocks.add(new Block(cell.rel().relative(cell.state().getValue(BedBlock.FACING)), cell.state().setValue(BedBlock.PART, BedPart.HEAD)));
        }
        return new Preview(building.name(), read.sizeX(), read.sizeY(), read.sizeZ(), List.copyOf(blocks));
    }

    /**
     * The player confirms: the building at {@code corner} (its lowest corner), turned {@code rotation} quarter-turns. Everything here is
     * untrusted: only the owner of the companion, only for the order that waits, only the building ordered, one of four turns, a corner
     * within {@link #MAX_DISTANCE} of the player in a loaded chunk, and a site the building can stand on. Null when the work goes on from
     * there; otherwise the reason in words for the player, and the order keeps waiting so the ghost can be moved.
     */
    public static String confirm(ServerPlayer player, String name, int rotation, BlockPos corner) {
        CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
        CompanionHouse house = companion == null ? null : companion.work.awaitingHouse();
        if (house == null) return "Я сейчас не жду места для постройки.";
        if (name == null || !house.building().equals(CompanionVillageBuildings.find(name))) return "Я жду место для «" + house.building().name() + "», а не для другой постройки.";
        String why = placeNew(player, companion, house, rotation, corner);
        if (why != null) return why;
        companion.workStatus(house.takeDropNote() + "Строю «" + house.building().name() + "» на " + corner.toShortString() + ", поворот " + rotation * 90 + "°.");
        return null;
    }

    private static String placeNew(ServerPlayer player, CompanionEntity companion, CompanionHouse house, int rotation, BlockPos corner) {
        if (rotation < 0 || rotation >= Rotation.values().length) return "Не понял, как повернуть постройку.";
        if (corner == null || companion.level() != player.level() || !(player.level() instanceof ServerLevel level)) return "Отсюда не получится построить.";
        if (corner.distSqr(player.blockPosition()) > (double) MAX_DISTANCE * MAX_DISTANCE) return "Это дальше " + MAX_DISTANCE + " блоков от тебя, так далеко не строю.";
        if (companion.work.buildPlans.hasLeftovers(new Site(house.building().name(), corner, rotation)))
            return "Забери остатки из сундука прошлой стройки или сдвинь призрак.";
        String why = house.place(level, corner, Rotation.values()[rotation], false);
        return why == null ? null : "Здесь строить нельзя: " + why + " Сдвинь призрак.";
    }

    /** The player gives the placement up: the order is dropped, the world and the bag are as they were. */
    public static void cancel(ServerPlayer player) {
        CompanionEntity companion = CompanionEvents.getOwnedCompanion(player);
        CompanionHouse house = companion == null ? null : companion.work.awaitingHouse();
        if (house == null) return;
        drop(companion, house);
        companion.workStatus("Ладно, не строю: место не выбрано, ничего не тронул.");
    }
}
