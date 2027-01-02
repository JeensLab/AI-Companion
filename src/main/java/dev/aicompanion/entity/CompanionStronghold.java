package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The end of «веди к крепости» (CompanionCourse): from the place where his eye went into the ground stairs down to the End's stronghold
 * (CompanionStairsDown), then on foot along its halls to the room of the portal, the player behind him. Ordered inside the stronghold it begins
 * with the walk, and no eye is thrown. Where the rooms lie he knows from the game's own map of its buildings, as with the fortress of the
 * Nether (CompanionSites), under the same switch; he walks only where there is a way, and digs through where the halls are cut off.
 */
final class CompanionStronghold {
    /** A piece of it: its box, whether its floor is stairs (nowhere to come down to), whether the portal stands in it. */
    record Room(BoundingBox box, boolean stairs, boolean portal) {
        boolean touches(Room other) { return box.inflatedBy(1).intersects(other.box); }
    }

    private enum Stage { SEARCH, ENTRANCE, DIG, WALK }

    /** The stairs begin this near him. */
    private static final int ENTRANCE = 16;
    /** A player farther than this and farther from the room than he is waited for, so long. */
    private static final int LAG = 20, WAIT_TICKS = 20 * 120;
    /** Walks that failed on the way before he says so. */
    private static final int FAILS = 6;
    /** Ground over his head past which he is under it, and how near the place new stairs begin where he stands. */
    private static final int DEEP = 6, NEAR_PLACE = 64;
    /** How far from the place the stairs still begin once he has asked to be led to dry land. */
    private static final int FAR_LAND = 160;

    private final CompanionCourse course;
    /** A GameTest, whose world has no stronghold, puts the rooms of its arena here, and the place its eyes fly to. */
    List<Room> arena;
    BlockPos place;
    private List<Room> rooms;
    private Stage stage;
    private BlockPos entrance, goal, to;
    /** The look for dry ground to begin on: from where, the ring looked at, the places he could not walk to. */
    private BlockPos from;
    private int ring;
    private final Set<BlockPos> unreached = new HashSet<>();
    /** Nowhere to begin was found: he asked to be led to dry land, and digs from there rather than walk back over the water. */
    private boolean stranded;
    /** Said once a trip: that he leads to dry land, and that the player is behind on the way down. */
    private boolean toldLand, toldLag;
    private Direction way;
    /** Kept past «стой»: the same order goes on with them. */
    private CompanionStairsDown stairs;
    private boolean cutThrough;
    /** The walk: the rooms from his to the portal's, the one asked for now, the floors asked. */
    private List<Room> halls;
    private int asked, fails;
    private Set<BlockPos> floors;
    private long began, waiting;

    CompanionStronghold(CompanionCourse course) { this.course = course; }

    boolean active() { return stage != null; }

    void end() {
        if (stage == Stage.DIG && stairs != null) stairs.pause();
        stage = null; to = null; halls = null; floors = null;
    }

    /** He or his player is in it: from here on foot. False when they are not, or he may not look at the map. */
    boolean inside(ServerLevel level) {
        if (!course.sites.on()) return false;
        var owner = course.w.owner;
        var player = owner.getOwnerPlayer();
        rooms = roomsAt(level, owner.blockPosition());
        if (rooms.isEmpty() && player != null && player.level() == level) rooms = roomsAt(level, player.blockPosition());
        if (rooms.stream().noneMatch(Room::portal)) return false;
        been(level);
        stage(level, Stage.WALK);
        cutThrough = false; fails = 0;
        return true;
    }

    /** He stands in it, whoever showed the way: known from now on, and no eye is thrown to find it again. */
    void been(ServerLevel level) {
        if (!course.sites.on()) return;
        var start = level.structureManager().getStructureWithPieceAt(course.w.owner.blockPosition(), StructureTags.EYE_OF_ENDER_LOCATED);
        if (start.isValid()) course.memory.found(level, start.getChunkPos().getMiddleBlockPosition(0), true);
    }

    /** The walk has come over the place: stairs down to it, else it is over here. */
    void over(ServerLevel level, BlockPos place, String said) {
        course.memory.found(level, place, true);
        String cannot = descend(level, place, false);
        if (cannot != null) course.w.finish(true, said + cannot);
    }

    /**
     * The same order again past «стой», a trouble on the way or a loaded save, once he has been over the place: on by his stairs, or with new
     * ones from where he stands near it (the shore of a lake over it, the depth he is at). No eye is thrown, nothing is walked back.
     */
    boolean goOn(ServerLevel level) {
        BlockPos place = course.sites.on() ? course.memory.sunkPlace(level) : null;
        if (place == null) return false;
        var owner = course.w.owner;
        if (!(stairs != null && stairs.stillBy()) && Math.hypot(place.getX() - owner.getX(), place.getZ() - owner.getZ()) > (stranded ? FAR_LAND : NEAR_PLACE)) return false;
        return descend(level, place, true) == null;
    }

    /** Far under the ground of his column. */
    private boolean deep(ServerLevel level) {
        BlockPos at = course.w.owner.blockPosition();
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) - at.getY() > DEEP;
    }

    /** Over the place an eye showed: the stairs down begin. Null, or what to add to «Крепость под нами» when they cannot. */
    private String descend(ServerLevel level, BlockPos place, boolean again) {
        var w = course.w;
        if (!course.sites.on()) return "";
        rooms = roomsFrom(level, place);
        if (rooms.isEmpty()) return "";
        if (!CompanionStairsDown.canDig(w)) return " Спуск копать нечем: дай каменную кирку и скажи «веди к крепости».";
        cutThrough = false; fails = 0; toldLand = toldLag = false;
        if (stairs != null && stairs.stillBy()) { stage(level, Stage.DIG); return null; }
        boolean under = deep(level);
        var near = under ? new CompanionShaftPlan.Entrance(CompanionExpeditionRecord.standingCell(level, w.owner), w.owner.getDirection())
                : CompanionShaftPlan.chooseEntrance(level, w.owner.blockPosition(), ENTRANCE);
        if (near == null) {
            // Over a lake or on a beach of sand: dry ground is looked for farther off, and he leads there.
            from = w.owner.blockPosition(); ring = 0; unreached.clear();
            stage(level, Stage.SEARCH);
            w.owner.workStatus("Крепость под нами. Ищу сушу, откуда копать.");
            return null;
        }
        from = null;
        if (!begin(level, near)) return "";
        if (under) w.owner.workStatus("Копаю дальше вниз, к крепости.");
        else if (again) course.say("Крепость тут рядом под землёй: копаю к ней ступени отсюда.", "Копаю ступени отсюда, иди за мной.");
        else course.say("Око ушло в землю: крепость прямо под нами. Копаю к ней ступени вниз и веду товарища за собой.", "Крепость под нами. Копаю ступени вниз, иди за мной.");
        return null;
    }

    /** To this place and down from it to the nearest hall below; false with no hall under it. */
    private boolean begin(ServerLevel level, CompanionShaftPlan.Entrance start) {
        // The nearest hall first, and only as many looked over as it takes: a stronghold has a hundred, too many to look over in one tick.
        BlockPos feet = start.feet(), best = rooms.stream().filter(room -> !room.stairs && room.box.minY() + 1 < feet.getY())
                .sorted(Comparator.comparingInt((Room room) -> way(feet, room.box.getCenter().atY(room.box.minY() + 1))))
                .map(room -> middle(level, room)).filter(floor -> floor != null && floor.getY() < feet.getY()).findFirst().orElse(null);
        if (best == null) return false;
        stranded = false;
        entrance = start.feet(); way = start.direction(); goal = best; stairs = null;
        stage(level, Stage.ENTRANCE);
        return true;
    }

    /** One ring a tick: no tick pays for the whole look. */
    private void search(ServerLevel level) {
        var w = course.w;
        if (ring > CompanionDescentGround.FARTHEST) {
            stranded = true;
            w.finish(false, "Крепость под нами, но в " + CompanionDescentGround.FARTHEST + " блоках вокруг " + (unreached.isEmpty() ? "копать неоткуда: везде вода у самых ног или постройки."
                    : "до мест, где копать, пешком не дойти.") + " Отведи меня на сушу пошире и скажи «веди к крепости».");
            return;
        }
        var found = CompanionDescentGround.onRing(level, from, ring, unreached);
        ring += ring < 16 ? 2 : 4;
        if (found == null) return;
        if (!begin(level, found)) { w.finish(true, "Крепость под нами."); return; }
        String where = (int) Math.round(Math.sqrt(from.distSqr(found.feet()))) + " блоках " + CompanionDescentGround.side(from, found.feet());
        if (toldLand) w.owner.workStatus("Пробую другое место, в " + where + ".");
        else course.say("Крепость под нами, а копать начну с суши, в " + where + ". Веду товарища туда, потом вниз ступенями.", "Копать начну с суши, иди за мной.");
        toldLand = true;
    }

    /** As many steps down as it is deep, or as it is far. */
    private static int way(BlockPos from, BlockPos to) {
        return Math.max(from.getY() - to.getY(), Math.abs(from.getX() - to.getX()) + Math.abs(from.getZ() - to.getZ()));
    }

    private void stage(ServerLevel level, Stage next) {
        stage = next; to = null; halls = null; floors = null; waiting = -1;
        began = level.getGameTime();
        course.w.deadline = began + 20L * (CompanionCourse.LIMIT_SECONDS + 60);
        course.w.route.stop();
        course.w.owner.travel().reset();
    }

    void tick(ServerLevel level) {
        var w = course.w;
        if (w.owner.social.fightHolds()) return;
        if (level.getGameTime() - began >= CompanionCourse.LIMIT_SECONDS * 20L) { w.finish(false, "Спускаемся уже двадцать минут, остановился передохнуть. Скажи «веди к крепости» — пойдём дальше."); return; }
        switch (stage) {
            case SEARCH -> search(level);
            case ENTRANCE -> {
                if (awaits(level, entrance)) return;
                var step = w.route.legs(entrance, 1.5);
                if (step == CompanionTravel.Step.WALKING) return;
                w.route.legsEnd(step == CompanionTravel.Step.NEAR);
                if (step == CompanionTravel.Step.FAILED) {
                    // A place found farther off that he cannot walk to: the look goes on past it.
                    if (from != null && unreached.add(entrance)) { stage(level, Stage.SEARCH); return; }
                    w.finish(false, "Крепость под нами, но к месту для спуска не подойти."); return;
                }
                stairs = new CompanionStairsDown(w, level, entrance, way, goal, boxes(rooms), boxes(rooms.stream().filter(room -> !room.stairs).toList()));
                stage(level, Stage.DIG);
            }
            case DIG -> { if (!stairs.taking(level) && !awaits(level, goal)) dig(level); }
            case WALK -> walk(level);
        }
    }

    /** On the way to the dry land and down the stairs: with the player behind he stands and waits, and after two minutes it is over. */
    private boolean awaits(ServerLevel level, BlockPos ahead) {
        var owner = course.w.owner;
        var player = owner.getOwnerPlayer();
        if (player == null || player.level() != level || player.distanceTo(owner) <= LAG || player.distanceToSqr(ahead.getCenter()) < owner.distanceToSqr(ahead.getCenter())) { waiting = -1; return false; }
        long now = level.getGameTime();
        if (waiting < 0) {
            waiting = now; course.w.route.stop(); owner.travel().reset();
            if (stairs != null) stairs.pause();
            String where = "Жду тебя, я " + CompanionDescentGround.side(player.blockPosition(), owner.blockPosition()) + " от тебя.";
            if (toldLag) owner.workStatus(where);
            else course.say("Веду товарища к спуску в крепость, а он отстал. Стою и жду: пусть идёт " + CompanionDescentGround.side(player.blockPosition(), owner.blockPosition()) + ".", where);
            toldLag = true;
        }
        course.w.progress.waiting();
        owner.getLookControl().setLookAt(player, 30, 30);
        if (now - waiting > WAIT_TICKS) course.w.finish(false, (stage == Stage.DIG ? "Ты так и не спустился" : "Ты отстал") + ", дальше без тебя не пойду. Я " + CompanionDescentGround.side(player.blockPosition(), owner.blockPosition()) + " от тебя.");
        return true;
    }

    private void dig(ServerLevel level) {
        var w = course.w;
        switch (stairs.tick(level)) {
            case WORKING -> { }
            case ARRIVED -> {
                stairs = null;
                stage(level, Stage.WALK);
                if (cutThrough) return;
                if (rooms.stream().noneMatch(Room::portal)) { w.finish(true, "Спустились: мы в крепости."); return; }
                course.say("Прокопал ступени, мы внутри крепости Края. Веду товарища к комнате портала.", "Мы в крепости. Веду к порталу.");
            }
            case NO_TOOL -> w.finish(false, stairs.noTool().isEmpty() ? "Кирка кончилась. Дай каменную и скажи «веди к крепости» — докопаю." : stairs.noTool());
            case STUCK -> {
                String why = stairs.why;
                stairs = null;
                w.finish(false, "Спуск упёрся: " + why + ". Отойдём блоков на двадцать, скажи «веди к крепости» — начну с другого места.");
            }
        }
    }

    /** Along the halls: to the portal's room if there is a way to it, else as far towards it as there is one, and from there again. */
    private void walk(ServerLevel level) {
        var w = course.w;
        var owner = w.owner;
        Room last = rooms.stream().filter(Room::portal).findFirst().orElseThrow();
        if (waits(level, last)) return;
        if (wellInside(last, owner.blockPosition())) { arrived(); return; }
        if (to != null) {
            var step = w.route.legs(to, last.box.isInside(to) ? .7 : 1.5);
            if (step == CompanionTravel.Step.WALKING) return;
            w.route.legsEnd(step == CompanionTravel.Step.NEAR);
            to = null; halls = null;
            if (step == CompanionTravel.Step.FAILED && ++fails > FAILS) through(level, last);
            return;
        }
        if (!owner.onGround() && !owner.isInWater()) return;
        if (halls == null) { halls = halls(owner.blockPosition(), last); asked = halls.size() - 1; floors = null; }
        if (floors == null) floors = halls.get(asked) == last ? deepIn(level, last) : floors(level, halls.get(asked));
        var reach = floors.isEmpty() ? null : w.route.cells(floors, 1);
        if (reach != null && reach.busy()) return;
        if (reach != null && reach.found()) { to = reach.path().getTarget(); return; }
        floors = null;
        // Half the way to it, then half of that: the farthest hall with a way to it costs a few searches, not one for each.
        if (asked > 1) asked = (asked + 1) / 2; else through(level, last);
    }

    private void arrived() { course.w.finish(true, "Пришли: вот комната портала Края. Скажи «вставь очи» — вставлю, что есть."); }

    /** No way along the halls (a cave has cut them, a door of iron): stairs through the rock to the room itself, once. */
    private void through(ServerLevel level, Room last) {
        var w = course.w;
        // Inside its walls already, with no way farther in (by the spawner, at the lava): that is the room.
        if (last.box.inflatedBy(-1).isInside(w.owner.blockPosition())) { arrived(); return; }
        if (!level.hasChunkAt(last.box.getCenter())) {
            int far = (int) Math.round(Math.sqrt(w.owner.blockPosition().distSqr(last.box.getCenter())));
            w.finish(false, "Комната портала впереди, блоков за " + far + ", но та часть крепости ещё не прогрузилась. Подойдём ближе — скажи «веди к крепости».");
            return;
        }
        BlockPos from = CompanionExpeditionRecord.standingCell(level, w.owner), floor = middle(level, last);
        if (cutThrough || floor == null || floor.getY() > from.getY() || !CompanionStairsDown.canDig(w)) {
            int far = (int) Math.round(Math.sqrt(from.distSqr(last.box.getCenter())));
            w.finish(false, "Комната портала рядом, блоков за " + far + ", но прохода к ней не нашёл" + (CompanionStairsDown.canDig(w) ? "." : ", а копать нечем: дай каменную кирку."));
            return;
        }
        cutThrough = true; fails = 0;
        stairs = new CompanionStairsDown(w, level, from, Direction.getNearest(floor.getX() - from.getX(), 0, floor.getZ() - from.getZ()), floor, boxes(rooms), List.of(last.box));
        stage(level, Stage.DIG);
        w.owner.workStatus("Проход к порталу завален, прокапываюсь напрямую.");
    }

    /** The player is behind: he stands and waits, and after two minutes the walk is over. */
    private boolean waits(ServerLevel level, Room last) {
        var owner = course.w.owner;
        var player = owner.getOwnerPlayer();
        BlockPos room = last.box.getCenter();
        if (player == null || player.level() != level || player.distanceTo(owner) <= LAG || player.distanceToSqr(room.getCenter()) < owner.distanceToSqr(room.getCenter())) { waiting = -1; return false; }
        long now = level.getGameTime();
        if (waiting < 0) {
            waiting = now; to = null; halls = null; course.w.route.stop(); owner.travel().reset();
            course.lagLine.say(course, now, "Я уже внизу, в крепости Края, а товарищ отстал. Стою и жду его: пусть спускается по моим ступеням.", "Я в крепости, спускайся по ступеням. Жду.");
        }
        // Waiting for him is no «стоял без продвижения» to the work's watch.
        course.w.progress.waiting();
        owner.getLookControl().setLookAt(player, 30, 30);
        if (now - waiting > WAIT_TICKS) course.w.finish(false, "Ты так и не спустился, дальше без тебя не пойду.");
        return true;
    }

    /** The rooms from the one he is in (or the nearest) to the portal's, each touching the next, as the game sets hall to hall; the portal's alone when they do not. */
    private List<Room> halls(BlockPos from, Room last) {
        Room here = rooms.stream().min(Comparator.comparingDouble(room -> apart(room.box, from))).orElseThrow();
        Map<Room, Room> next = new HashMap<>(Map.of(last, last));
        List<Room> queue = new ArrayList<>(List.of(last));
        for (int i = 0; i < queue.size() && !next.containsKey(here); i++)
            for (Room room : rooms) if (!next.containsKey(room) && room.touches(queue.get(i))) { next.put(room, queue.get(i)); queue.add(room); }
        List<Room> halls = new ArrayList<>(List.of(here));
        while (halls.getLast() != last) halls.add(next.getOrDefault(halls.getLast(), last));
        return halls;
    }

    private static double apart(BoundingBox box, BlockPos from) {
        int dx = Math.max(0, Math.max(box.minX() - from.getX(), from.getX() - box.maxX())), dy = Math.max(0, Math.max(box.minY() - from.getY(), from.getY() - box.maxY())),
                dz = Math.max(0, Math.max(box.minZ() - from.getZ(), from.getZ() - box.maxZ()));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Two blocks in from its walls, at any height between its floor and its roof. */
    private static boolean wellInside(Room room, BlockPos pos) {
        return pos.getY() > room.box.minY() && pos.getY() < room.box.maxY() && room.box.inflatedBy(-2).isInside(pos.getX(), room.box.getCenter().getY(), pos.getZ());
    }

    /** Where one stands well inside a room, past the doorway the player comes in by; anywhere in it when there is no such floor. */
    private static Set<BlockPos> deepIn(ServerLevel level, Room room) {
        Set<BlockPos> all = floors(level, room), deep = new HashSet<>(all);
        deep.removeIf(pos -> !wellInside(room, pos));
        return deep.isEmpty() ? all : deep;
    }

    /** Where one stands in a room, none by lava. */
    static Set<BlockPos> floors(ServerLevel level, Room room) {
        BoundingBox box = room.box;
        Set<BlockPos> floors = new HashSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX() + 1, box.minY() + 1, box.minZ() + 1, box.maxX() - 1, box.maxY() - 2, box.maxZ() - 1))
            if (loadedAround(level, pos) && level.getFluidState(pos.below()).isEmpty() && CompanionCourse.stands(level, pos) && !CompanionCourse.lavaNear(level, pos)) floors.add(pos.immutable());
        return floors;
    }

    private static boolean loadedAround(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos.offset(-2, 0, -2)) && level.hasChunkAt(pos.offset(2, 0, 2)) && level.hasChunkAt(pos.offset(-2, 0, 2)) && level.hasChunkAt(pos.offset(2, 0, -2));
    }

    /** The lowest floor of a room, the nearest to its middle. */
    private static BlockPos middle(ServerLevel level, Room room) {
        BlockPos centre = room.box.getCenter();
        return floors(level, room).stream().min(Comparator.comparingInt((BlockPos pos) -> pos.getY())
                .thenComparingInt(pos -> Math.abs(pos.getX() - centre.getX()) + Math.abs(pos.getZ() - centre.getZ()))).orElse(null);
    }

    private static List<BoundingBox> boxes(List<Room> rooms) { return rooms.stream().map(Room::box).toList(); }

    /** The rooms of the stronghold this place is in; none outside. */
    private List<Room> roomsAt(ServerLevel level, BlockPos at) {
        if (arena != null) return arena.stream().anyMatch(room -> room.box.isInside(at)) ? arena : List.of();
        return rooms(level.structureManager().getStructureWithPieceAt(at, StructureTags.EYE_OF_ENDER_LOCATED));
    }

    /** The rooms of the stronghold that begins in the chunk an eye flew to. */
    private List<Room> roomsFrom(ServerLevel level, BlockPos place) {
        if (arena != null) return arena;
        var chunk = level.getChunkSource().getChunkNow(place.getX() >> 4, place.getZ() >> 4);
        if (chunk == null) return List.of();
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return chunk.getAllStarts().entrySet().stream().filter(start -> registry.wrapAsHolder(start.getKey()).is(StructureTags.EYE_OF_ENDER_LOCATED))
                .map(start -> rooms(start.getValue())).filter(found -> !found.isEmpty()).findFirst().orElse(List.of());
    }

    private static List<Room> rooms(StructureStart start) {
        if (!start.isValid()) return List.of();
        return start.getPieces().stream().map(piece -> new Room(piece.getBoundingBox(), piece.getType() == StructurePieceType.STRONGHOLD_START
                || piece.getType() == StructurePieceType.STRONGHOLD_STAIRS_DOWN || piece.getType() == StructurePieceType.STRONGHOLD_STRAIGHT_STAIRS_DOWN,
                piece.getType() == StructurePieceType.STRONGHOLD_PORTAL_ROOM)).toList();
    }
}
