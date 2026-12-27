package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.aicompanion.entity.CompanionBoatHeadingRoute.lateral;
import static dev.aicompanion.entity.CompanionBoatHeadingRoute.turnAngle;
import static dev.aicompanion.entity.CompanionBoatHeadingRoute.turned;
import static dev.aicompanion.entity.CompanionBoatReturnRoute.backward;

/** One explicit command, from the first bank to the actual pickup of the boat. */
public final class CompanionBoatCrossing {
    public static final String ACTION = "row_boat";
    static final String TURN = "row_turn";
    private static final String BOARD = "board", PASSENGER = "passenger";
    private static final String FORWARD = "forward", STRAIGHT = "straight";
    private static final String BACK = "back", SHORT_BACK = "short_back";
    private static final String LANDMARK = "landmark";
    private static final String DOCK = "dock";
    private static final String SWAP = "swap";
    private static final String PLAYER_AT_HELM = "Ты сейчас за вёслами. Скажи «поменяемся местами», чтобы я повёл.";
    private static final String READY = "ready", WAIT_PASSENGER = "wait_passenger", PAUSE = "pause", RESUME = "resume";
    static final String READY_STATUS = "Жду, пока ты подтвердишь старт.";
    public static final int LIMIT_SECONDS = 90;
    static final String MARK = "aicompanion:crossing_boat";
    private static final String RECOVERY = "aicompanion:crossing_boat_recovery";
    private static final String RIDE = "ride:";
    private static final String NO_SEAT = "Нужна пустая двухместная лодка или плот. Оставь лодку у берега или положи её мне в сумку.";
    private static final String NO_WAY = "В этом направлении не нашёл безопасной переправы.";
    private static final double REACH = 3;

    private final CompanionWork work;
    private final CompanionEntity owner;
    private Vec3 direction;
    private final Vec3 initialSide, landmark;
    private final String initialAim;
    private final boolean passengerRide;
    private List<CompanionBoatRoute.Launch> launches;
    private int launchIndex;
    private CompanionWaterRoute search, turn;
    private Boat boat, offered;
    private Vec3 offeredWater;
    private long nextBoatCheck;
    private boolean askedForBoat;
    private boolean launching, borrowed, passengerJoined, waitingForExit, awaitingCourse, pausedAfloat;
    private boolean passengerReady, readyOnTurn, turnDocks, docking, pausedByPlayer, turnAfterPause;
    private Vec3 turnStart;
    private final ArrayDeque<Vec3> traveled = new ArrayDeque<>();
    private BlockPos coastRetry;
    private Vec3 landing;
    private final CompanionBoatMotion motion = new CompanionBoatMotion();
    private long nextHit, recoverUntil;
    private int hits;
    private ItemEntity drop;
    private boolean pickedUp;
    private final String picture; // The one the order was given over (CompanionOrderSight), or «auto».

    private CompanionBoatCrossing(CompanionWork work, Vec3 direction, Vec3 initialSide, Vec3 landmark, String aim, boolean passengerRide, String slot) {
        picture = slot;
        this.work = work;
        this.owner = work.owner;
        this.direction = direction;
        this.initialSide = initialSide;
        this.landmark = landmark;
        initialAim = aim;
        this.passengerRide = passengerRide;
        awaitingCourse = BOARD.equals(aim) || PASSENGER.equals(aim);
    }

    public static boolean validOrder(String item, int count, String location, String slot) {
        if (count != 1 || !"near_player".equals(location) || !CompanionOrderSight.valid(slot)) return false;
        String aim = rideRequest(item) ? item.substring(RIDE.length()) : item;
        return "look".equals(aim) || LANDMARK.equals(aim) || CompanionCoastRoute.isCoastal(aim) || turnAngle(aim) != 0
                || CompanionCourse.compassVector(aim) != null || rideRequest(item) && (BOARD.equals(aim) || PASSENGER.equals(aim) || headingCourse(aim) || CompanionBoatChannelRoute.goal(aim) != null || CompanionBoatMarker.valid(aim));
    }

    static CompanionActionResult refusal(CompanionEntity owner, String item, int count, String location, String cell) {
        if (!validOrder(item, count, location, cell))
            return CompanionActionResult.failed(CompanionCoastRoute.invalidOrder(item) ? CompanionCoastRoute.setbackHint() : "Скажи, куда плыть, или попроси меня сесть в лодку.");
        if (!"ride:passenger".equals(item) && !"ride:board".equals(item) && owner.getVehicle() instanceof Boat seat
                && (CompanionBoatSeats.playerHasHelm(owner, seat) || rideRequest(item) && seat.getFirstPassenger() == owner.getOwnerPlayer()))
            return CompanionActionResult.blocked(PLAYER_AT_HELM);
        if (!owner.boatCrossing()) return CompanionActionResult.blocked("Самостоятельная переправа выключена в настройках поведения.");
        if (!rideRequest(item) && !(owner.getVehicle() instanceof Boat seat && owns(owner, seat) && seat.getControllingPassenger() == owner)
                && CompanionBoatClutch.boatSlot(owner) < 0)
            return CompanionActionResult.blocked("В сумке нет лодки. Положи туда лодку или плот.");
        return null;
    }

    static CompanionActionResult start(CompanionWork work, ServerLevel level, String heading, int count, String location, String cell) {
        var refused = refusal(work.owner, heading, count, location, cell);
        if (refused != null) return refused;
        ServerPlayer player = work.owner.getOwnerPlayer();
        if (player == null || player.level() != level || !player.isAlive())
            return CompanionActionResult.blocked("Для переправы мне нужно получить команду в этом мире.");
        boolean withPlayer = rideRequest(heading);
        if (withPlayer) heading = heading.substring(RIDE.length());
        var marker = CompanionBoatMarker.valid(heading) ? CompanionBoatMarker.resolve(work.owner, player, heading) : null;
        if (marker != null && marker.refusal() != null) return marker.refusal();
        if (marker != null) heading = CompanionBoatMarker.PREFIX + marker.name();
        boolean needsPoint = LANDMARK.equals(heading) || "island".equals(heading);
        Vec3 landmark = marker != null ? marker.point() : needsPoint ? CompanionBoatRoute.pointedLandmark(player, cell) : null;
        if (needsPoint && (landmark == null || horizontal(landmark, work.owner.position()) < 3))
            return CompanionActionResult.blocked(CompanionBoatRoute.noLandmark(cell));
        Vec3 direction = landmark == null ? CompanionCourse.compassVector(heading) : toward(work.owner.position(), landmark);
        Vec3 initialSide = null;
        if (direction == null) {
            direction = CompanionBoatHeadingRoute.viewDirection(player, heading, cell);
            int angle = turnAngle(heading);
            if (angle != 0) {
                initialSide = lateral(direction, angle);
                direction = turned(direction, angle);
            }
        }
        if (backward(heading)) {
            if (work.owner.getVehicle() instanceof Boat seat) direction = Vec3.directionFromRotation(0, seat.getYRot());
            direction = direction.scale(-1);
        }
        CompanionBoatCrossing crossing = new CompanionBoatCrossing(work, direction, initialSide, landmark, heading, withPlayer, cell);
        if (work.owner.getVehicle() instanceof Boat seat && owns(work.owner, seat) && seat.getControllingPassenger() == work.owner) {
            if (withPlayer && seat instanceof ChestBoat) return CompanionActionResult.blocked(NO_SEAT);
            Vec3 water = CompanionBoatRoute.boardingPoint(work.owner, level, seat, crossing.awaitingCourse, withPlayer);
            if (water == null) return CompanionActionResult.blocked("Здесь не могу вывести лодку на открытую воду.");
            crossing.boat = seat;
            crossing.borrowed = !CompanionBoatSeats.launched(work.owner, seat);
            crossing.search = crossing.initialRoute(water, true);
        }
        work.rowing = crossing;
        work.job = CompanionWork.Job.ROW;
        work.phase = CompanionWork.Phase.ROW;
        work.deadline = level.getGameTime() + LIMIT_SECONDS * 20L;
        work.taskId++;
        work.owner.workStatus(withPlayer ? "Готовлю лодку." : "Ищу берег для переправы.");
        if (withPlayer && crossing.boat != null) crossing.offerSeat();
        return CompanionActionResult.accepted(!withPlayer ? "Ищу, где переплыть на лодке."
                : crossing.takesRearSeat() ? "Подойду к лодке и сяду пассажиром." : "Подготовлю лодку. Садись вторым, когда я позову.");
    }

    static CompanionActionResult turn(ServerPlayer player, String aim, int count, String slot, String location) {
        int angle = turnAngle(aim);
        boolean boardingAnswer = READY.equals(aim) || WAIT_PASSENGER.equals(aim) || PAUSE.equals(aim) || RESUME.equals(aim);
        if (angle == 0 && !LANDMARK.equals(aim) && !DOCK.equals(aim) && !CompanionCoastRoute.isCoastal(aim) && !boardingAnswer && !SWAP.equals(aim)
                || count != 1 || !CompanionOrderSight.valid(slot) || !"near_player".equals(location))
            return CompanionActionResult.failed("Скажи «левее» или «правее».");
        var companion = CompanionEvents.getOwnedCompanion(player);
        if (companion == null || companion.level() != player.level())
            return CompanionActionResult.blocked("Скажи это, когда я за вёслами.");
        if (SWAP.equals(aim)) return CompanionBoatSeats.swap(companion, player);
        if (companion.work.rowing == null) return CompanionActionResult.blocked("Скажи это, когда я за вёслами.");
        return boardingAnswer ? companion.work.rowing.boardingReply(player, aim)
                : companion.work.rowing.requestTurn(player, aim, angle, slot);
    }

    /** Course changes affect the current ride. New trips still enter the task queue. */
    public static CompanionActionResult retarget(ServerPlayer player, String aim, String slot) {
        var companion = CompanionEvents.getOwnedCompanion(player);
        if (companion == null || companion.level() != player.level()) return null;
        if (CompanionCoastRoute.invalidOrder(aim)) return CompanionActionResult.failed(CompanionCoastRoute.setbackHint());
        if (("ride:board".equals(aim) || "ride:passenger".equals(aim)) && CompanionBoatSeats.sharesBoat(companion, player))
            return CompanionBoatSeats.chooseRole(companion, player, "ride:board".equals(aim));
        var crossing = companion.work.rowing;
        if (crossing == null) return null;
        if (rideRequest(aim)) {
            if (!crossing.passengerRide) return null;
            aim = aim.substring(RIDE.length());
            if (PASSENGER.equals(aim) && crossing.takesRearSeat()) return CompanionActionResult.ok("Иду к лодке, сяду пассажиром.");
            if (BOARD.equals(aim)) {
                if (crossing.landing != null || crossing.takesRearSeat()) return null;
                Boat seat = crossing.boat;
                return CompanionActionResult.ok(seat != null && crossing.riding(seat) && seat.getControllingPassenger() == companion
                        ? "Я за вёслами." : "Готовлю лодку. Позову, когда сяду.");
            }
            int angle = turnAngle(aim);
            if (angle != 0) return crossing.requestTurn(player, aim, angle, slot);
            if (headingCourse(aim) || CompanionBoatChannelRoute.goal(aim) != null || CompanionBoatMarker.valid(aim)
                    || LANDMARK.equals(aim) || "look".equals(aim)) return crossing.requestTurn(player, aim, 0, slot);
        }
        return CompanionCoastRoute.isCoastal(aim) ? crossing.requestTurn(player, aim, 0, slot) : null;
    }

    private CompanionActionResult requestTurn(ServerPlayer player, String aim, int angle, String slot) {
        ServerLevel level = player.serverLevel();
        if (boat == null || !riding(boat) || boat.getControllingPassenger() != owner || !owns(owner, boat))
            return CompanionActionResult.blocked(waitingForBoat() ? "Готовлю лодку. Позову, когда сяду." : "Скажи это, когда я за вёслами.");
        if (FORWARD.equals(aim) && pausedByPlayer && (turn != null || !awaitingCourse)) return boardingReply(player, RESUME);
        if (DOCK.equals(aim) && waitingForExit) return CompanionActionResult.ok("Уже у берега. Можно выходить.");
        int setback = CompanionCoastRoute.requestedSetback(aim);
        var coast = search instanceof CompanionCoastRoute route && route.continuous() ? route : null;
        if (setback > 0 && coast != null && coast.matches(aim, setback) && !pausedAfloat && !pausedByPlayer && turn == null) {
            if (passengerJoined && !passengerReady && player.getVehicle() == boat) boardingReply(player, READY);
            return CompanionActionResult.ok(passengerReady ? "Держу курс вдоль берега." : "Курс вдоль берега выбран. Жду тебя в лодке.");
        }
        Vec3 water = CompanionBoatRoute.departurePoint(owner, level, boat);
        if (water == null) return CompanionActionResult.blocked("Здесь пока не могу изменить курс.");
        if (DOCK.equals(aim)) {
            planTurn(CompanionBoatRoute.nearestBank(owner, level, water), true, null);
            return CompanionActionResult.ok("Ищу, где безопасно причалить.");
        }
        boolean needsPoint = LANDMARK.equals(aim) || "island".equals(aim);
        Vec3 point = needsPoint ? CompanionBoatRoute.pointedLandmark(player, slot) : null;
        if (needsPoint && (point == null || horizontal(boat.position(), point) < 3)) return CompanionActionResult.blocked(CompanionBoatRoute.noLandmark(slot));
        if (CompanionBoatMarker.valid(aim)) {
            var marker = CompanionBoatMarker.resolve(owner, player, aim);
            if (marker.refusal() != null) return marker.refusal();
            planTurn(new CompanionBoatChannelRoute(owner, water, toward(boat.position(), marker.point()), marker.point(), marker.name()), false, null);
            return CompanionActionResult.ok("Ищу водный путь к метке «" + marker.name() + "».");
        }
        Vec3 facing = Vec3.directionFromRotation(0, boat.getYRot());
        Vec3 look = CompanionBoatHeadingRoute.viewDirection(player, aim, slot);
        boolean sight = CompanionBoatHeadingRoute.sightCourse(aim);
        var goal = CompanionBoatChannelRoute.goal(aim);
        if (goal != null) {
            var route = new CompanionBoatChannelRoute(owner, water, awaitingCourse ? look : facing, goal);
            planTurn(route, false, null);
            return CompanionActionResult.ok(route.orderReply());
        }
        Vec3 basis = turn != null ? turn.direction() : awaitingCourse ? look : passengerRide ? facing : direction;
        if (setback > 0) {
            Vec3 coastHeading = point != null ? toward(boat.position(), point) : coast != null ? facing : look;
            var route = coast != null && point == null ? coast.retarget(water, coastHeading, aim)
                    : new CompanionCoastRoute(owner, water, coastHeading, point, passengerRide, aim);
            planTurn(route, false, null);
            return CompanionActionResult.ok(point != null ? "Ищу путь вокруг острова." : route.courseReply());
        }
        if (FORWARD.equals(aim) && !awaitingCourse && !pausedAfloat && !waitingForExit && !docking && search != null) {
            if (passengerJoined && !passengerReady) boardingReply(player, READY);
            return CompanionActionResult.ok(passengerReady ? "Продолжаю по выбранному маршруту." : "Жду тебя в лодке.");
        }
        Vec3 course = needsPoint ? toward(boat.position(), point) : sight ? look : switch (aim) {
            case "look" -> look;
            case FORWARD, STRAIGHT -> awaitingCourse ? look : facing;
            case BACK, SHORT_BACK -> facing.scale(-1);
            default -> angle == 0 ? CompanionCourse.compassVector(aim) : turned(basis, angle);
        };
        CompanionWaterRoute current = turn != null ? turn : search;
        if (angle != 0 && current != null) {
            Vec3 end = CompanionBoatHeadingRoute.correctionEnd(owner, level, water, course,
                    current instanceof CompanionCoastRoute coastal && coastal.avoidsRivers());
            CompanionWaterRoute corrected = current.afterCorrection(end, course);
            if (corrected != null) {
                if (end.equals(water)) return CompanionActionResult.blocked("В эту сторону с курса не свернуть. Цель прежняя.");
                planTurn(corrected, turn != null ? turnDocks : docking, water);
                return CompanionActionResult.ok(angle < 0 ? "Беру левее. Цель прежняя." : "Беру правее. Цель прежняя.");
            }
        }
        CompanionWaterRoute route = headingCourse(aim) || angle != 0 && (cruising() || awaitingCourse)
                ? new CompanionBoatHeadingRoute(owner, water, course)
                : new CompanionBoatRoute(owner, BlockPos.containing(water), course, true, angle == 0 ? null : lateral(basis, angle), point);
        if (sight || CompanionCourse.compassVector(aim) != null || FORWARD.equals(aim)) {
            route = new CompanionBoatChannelRoute(owner, water, course,
                    FORWARD.equals(aim) ? CompanionBoatChannelRoute.Goal.CHANNEL : CompanionBoatChannelRoute.Goal.HEADING);
        }
        if (backward(aim)) route = CompanionBoatReturnRoute.create(owner, water, course, traveled, SHORT_BACK.equals(aim));
        planTurn(route, false, null);
        if (backward(aim)) return CompanionActionResult.ok("Проверяю путь назад.");
        if (headingCourse(aim)) return CompanionActionResult.ok("Проверю путь в этом направлении.");
        if ("look".equals(aim)) return CompanionActionResult.ok("Ищу переправу на другой берег.");
        return CompanionActionResult.ok(needsPoint ? "Ищу безопасный берег у ориентира."
                : "Проверю, можно ли пройти " + (angle < 0 ? "левее." : "правее."));
    }

    private void planTurn(CompanionWaterRoute route, boolean dock, Vec3 correctionStart) {
        turn = route;
        turnStart = correctionStart;
        turnDocks = dock;
        turnAfterPause = pausedByPlayer;
        readyOnTurn = passengerJoined && !passengerReady;
        brake(boat);
    }

    private boolean checkTurn(ServerLevel level) {
        if (turn == null || pausedByPlayer && !turnAfterPause) return false;
        turn.search(level);
        if (turn.path() == null && !turn.exhausted()) return true;
        if (turn.path() != null) {
            boolean leavingDock = waitingForExit;
            direction = turn.direction();
            search = turn;
            motion.reset();
            if (turnStart != null) motion.prepend(turnStart, search.path().getFirst());
            waitingForExit = false;
            awaitingCourse = false;
            pausedAfloat = pausedByPlayer = false;
            coastRetry = null;
            docking = turnDocks;
            passengerReady |= readyOnTurn;
            if (passengerJoined && passengerReady) setPassengerTravelStatus(level);
            if (!passengerRide) work.deadline = level.getGameTime() + LIMIT_SECONDS * 20L;
            if (leavingDock) owner.autonomySay(search instanceof CompanionCoastRoute && cruising()
                    ? "Продолжаю вдоль берега." : "Отхожу от берега.", false);
        } else {
            owner.autonomySay(waitingForExit || awaitingCourse || pausedAfloat || pausedByPlayer ? "Не нашёл безопасного прохода. Жду на месте."
                    : "Не нашёл безопасного прохода. Продолжаю прежним курсом.", false);
        }
        turn = null;
        turnStart = null;
        readyOnTurn = false;
        return false;
    }

    private static boolean headingCourse(String aim) {
        return FORWARD.equals(aim) || STRAIGHT.equals(aim) || CompanionBoatHeadingRoute.sightCourse(aim)
                || backward(aim) || CompanionCourse.compassVector(aim) != null;
    }

    private CompanionWaterRoute initialRoute(Vec3 water, boolean afloat) {
        if (awaitingCourse) return null;
        if (CompanionBoatMarker.valid(initialAim)) return new CompanionBoatChannelRoute(owner, water, direction, landmark,
                initialAim.substring(CompanionBoatMarker.PREFIX.length()));
        if (CompanionCoastRoute.isCoastal(initialAim)) return new CompanionCoastRoute(owner, water, direction, landmark, passengerRide, initialAim);
        if (CompanionBoatChannelRoute.goal(initialAim) != null) return new CompanionBoatChannelRoute(owner, water, direction, CompanionBoatChannelRoute.goal(initialAim));
        if (passengerRide && (CompanionBoatHeadingRoute.sightCourse(initialAim) || CompanionCourse.compassVector(initialAim) != null))
            return new CompanionBoatChannelRoute(owner, water, direction, CompanionBoatChannelRoute.Goal.HEADING);
        if (passengerRide && FORWARD.equals(initialAim))
            return new CompanionBoatChannelRoute(owner, water, direction, CompanionBoatChannelRoute.Goal.CHANNEL);
        if (passengerRide && backward(initialAim)) return CompanionBoatReturnRoute.create(owner, water, direction, traveled, SHORT_BACK.equals(initialAim));
        if (passengerRide && headingCourse(initialAim)) return new CompanionBoatHeadingRoute(owner, water, direction);
        return new CompanionBoatRoute(owner, BlockPos.containing(water), direction, afloat, initialSide, landmark);
    }

    private static Vec3 toward(Vec3 from, Vec3 point) { return point.subtract(from).multiply(1, 0, 1).normalize(); }

    private static boolean rideRequest(String item) { return item != null && item.startsWith(RIDE); }

    public static int planLimitSeconds(String item) {
        // A passenger trip may switch to cruising after it starts. Let its server-side phases own their deadlines.
        return rideRequest(item) ? 0 : LIMIT_SECONDS + 10;
    }

    private boolean cruising() { return search != null && search.continuous(); }

    private boolean needsLaunchRoute() {
        return !awaitingCourse && !(search instanceof CompanionBoatHeadingRoute || search instanceof CompanionBoatChannelRoute);
    }

    private boolean waitingForBoat() { return passengerRide && offered == null && launches == null && boat == null; }

    private boolean findRideBoat(ServerLevel level) {
        long now = level.getGameTime();
        if (now < nextBoatCheck) return false;
        nextBoatCheck = now + 10;
        ServerPlayer player = owner.getOwnerPlayer();
        var nearby = CompanionBoatRoute.nearbyBoats(owner, level, player, picture, this::available);
        for (Boat seat : nearby) {
            var water = CompanionBoatRoute.boardingPoint(owner, level, seat, awaitingCourse, passengerRide);
            if (water == null) continue;
            offered = seat;
            offeredWater = water;
            search = initialRoute(water, true);
            owner.workStatus("Иду к лодке.");
            return true;
        }
        if (CompanionBoatClutch.boatSlot(owner, false) >= 0) {
            launches = CompanionBoatRoute.launches(owner, level, awaitingCourse ? null : direction);
            owner.workStatus("Ищу место, где спустить лодку из сумки.");
            return true;
        }
        if (CompanionBoatRoute.seekLooseBoat(owner, level)) return false;
        owner.workStatus("Жду лодку у берега или в сумке.");
        if (!askedForBoat) {
            askedForBoat = true;
            owner.autonomySay(CompanionBoatSeats.noUsableBoat(player, takesRearSeat(), !nearby.isEmpty(), NO_SEAT), false);
        }
        return false;
    }

    private boolean available(Boat seat) {
        return CompanionBoatSeats.canBoard(owner, seat, takesRearSeat());
    }

    private void approachBorrowed(ServerLevel level) {
        Vec3 water = available(offered) ? CompanionBoatRoute.boardingPoint(owner, level, offered, awaitingCourse, passengerRide) : null;
        if (water == null) {
            offered = null;
            search = null;
            work.route.stop();
            return;
        }
        if (!water.equals(offeredWater)) {
            offeredWater = water;
            search = initialRoute(water, true);
        }
        if (needsLaunchRoute() && search.path() == null) {
            search.search(level);
            if (search.exhausted() && search.path() == null) work.finish(false, refusalMessage());
            return;
        }
        if (CompanionBoatRoute.withinReach(owner, level, offered)) {
            if (owner.justGotOut()) return;
            if (!mount(offered)) work.finish(false, "Не смог сесть в лодку.");
            offered = null;
            return;
        }
        Vec3 bank = CompanionBoatRoute.bank(owner, level, offered.position(), null);
        if (bank == null ? work.route.legs(BlockPos.containing(water), 1.1) == CompanionTravel.Step.WALKING
                : approachBank(level, bank) || walkToBank(bank)) return;
        work.finish(false, "Не смог подойти к лодке. Подведи её ближе к берегу.");
    }

    static boolean owns(CompanionEntity owner, Boat boat) {
        var data = boat.getPersistentData();
        return data.hasUUID(MARK) && data.getUUID(MARK).equals(owner.getUUID());
    }

    boolean allowsMount(Boat seat) { return launching && seat == boat; }
    boolean riding(Boat seat) { return seat == boat && owner.getVehicle() == seat; }

    void tick(ServerLevel level) {
        if (!valid(level)) return;
        if (landing != null) { recover(level); return; }
        if (boat != null) {
            if (passengerRide && boat.isRemoved() && boat.getRemovalReason().shouldDestroy()) {
                work.finish(CompanionActionResult.cancelled("Лодку разбили. Иду за тобой."));
                owner.boatRide.followAfterLeaving();
            } else work.finish(false, "Потерял лодку по пути к берегу.");
            return;
        }
        if (passengerRide && offered == null && launches == null && !findRideBoat(level)) return;
        if (offered != null) { approachBorrowed(level); return; }
        if (launches == null) launches = CompanionBoatRoute.launches(owner, level, direction);
        if (launchIndex >= launches.size()) { work.finish(false, refusalMessage()); return; }
        var launch = launches.get(launchIndex);
        if (search == null) search = initialRoute(Vec3.atCenterOf(launch.water()), false);
        if (needsLaunchRoute()) {
            search.search(level);
            if (search.path() == null) {
                if (search.exhausted()) nextLaunch();
                return;
            }
        }
        Vec3 bank = launch.bank();
        if (approachBank(level, bank)) return;
        if (owner.onGround() && bank.distanceToSqr(owner.position()) <= .09) {
            if (owner.justGotOut()) return;
            if (!launch(level, launch.water())) nextLaunch();
            return;
        }
        if (!walkToBank(bank)) nextLaunch();
    }

    private boolean approachBank(ServerLevel level, Vec3 bank) {
        Vec3 offset = bank.subtract(owner.position());
        if (!owner.onGround() || offset.lengthSqr() <= .09 || offset.lengthSqr() > 4 || Math.abs(offset.y) >= .15
                || !level.noBlockCollision(owner, owner.getBoundingBox().expandTowards(offset))
                || !CompanionMiningNavigation.standable(owner, BlockPos.containing(owner.position().lerp(bank, .5)))) return false;
        owner.getNavigation().stop();
        owner.getMoveControl().setWantedPosition(bank.x, bank.y, bank.z, .7);
        return true;
    }

    private boolean walkToBank(Vec3 bank) {
        if (!work.route.legOver()) return true;
        if (!owner.onGround() && !owner.isInWater()) return true;
        // Launching needs the actual bank cell. A nearby higher step can still be out of reach.
        var reach = work.route.cells(Set.of(BlockPos.containing(bank)), 0);
        if (reach.busy() || CompanionRoute.NOT_SEARCHED.equals(reach.reason())) return true;
        if (!reach.found() || reach.path().getNodeCount() < 2) return false;
        work.route.walk(reach.path());
        return true;
    }

    private void nextLaunch() {
        work.route.stop();
        owner.travel().reset();
        search = null;
        launchIndex++;
    }

    private boolean launch(ServerLevel level, BlockPos water) {
        int slot = CompanionBoatClutch.boatSlot(owner, !passengerRide);
        if (slot < 0) { work.finish(false, "Лодки больше нет в сумке."); return true; }
        var stack = owner.getItem(slot);
        if (!CompanionBoatRoute.water(owner, level, water)) return false;
        Vec3 spot = CompanionBoatRoute.surface(level, water);
        Boat made = CompanionBoatClutch.boatOf(level, stack, spot);
        if (made == null || !CompanionBoatRoute.withinReach(owner, level, made)
                || !level.getEntities(made, made.getBoundingBox(), other -> other != owner && made.canCollideWith(other)).isEmpty())
            return false;
        made.setYRot(yaw(direction));
        if (!level.addFreshEntity(made)) return false;
        made.getPersistentData().putUUID(CompanionBoatSeats.LAUNCHED, owner.getUUID());
        if (!mount(made)) { made.discard(); return false; }
        owner.removeItem(slot, 1);
        level.gameEvent(owner, GameEvent.ENTITY_PLACE, spot);
        owner.swing(InteractionHand.MAIN_HAND, true);
        return true;
    }

    private boolean mount(Boat seat) {
        var data = seat.getPersistentData();
        boolean marked = owns(owner, seat);
        data.putUUID(MARK, owner.getUUID());
        boat = seat;
        launching = true;
        boolean seated = owner.startRiding(seat);
        launching = false;
        if (!seated) {
            if (!marked) data.remove(MARK);
            boat = null;
            return false;
        }
        borrowed = !CompanionBoatSeats.launched(owner, seat);
        work.route.stop();
        owner.travel().reset();
        owner.resetFallDistance();
        seat.positionRider(owner);
        if (passengerRide) offerSeat();
        else owner.workStatus("Гребу к берегу.");
        return true;
    }

    boolean atDock() { return waitingForExit; }
    void leaveRide(String message) {
        docking = false;
        work.finish(CompanionActionResult.cancelled(message));
    }

    private boolean takesRearSeat() { return PASSENGER.equals(initialAim); }

    private void offerSeat() {
        CompanionBoatSeats.assign(boat, owner, takesRearSeat() ? owner.getOwnerPlayer() : owner);
        if (takesRearSeat()) return;
        brake(boat);
        owner.workStatus("Жду тебя на втором месте в лодке.");
        owner.autonomySay("Я за вёслами. Садись вторым.", false);
    }

    private CompanionActionResult boardingReply(ServerPlayer player, String answer) {
        if (!passengerRide || !passengerJoined || boat == null || !riding(boat) || player.getVehicle() != boat
                || boat.getControllingPassenger() != owner)
            return CompanionActionResult.blocked("Сначала садись на второе место.");
        if (PAUSE.equals(answer)) {
            brake(boat);
            pausedByPlayer = !pausedAfloat && !waitingForExit;
            turnAfterPause = false;
            work.deadline = Long.MAX_VALUE;
            owner.workStatus("Стою на воде. Могу продолжить или причалить.");
            return CompanionActionResult.ok(owner.getLastTaskResult());
        }
        readyOnTurn = false;
        if (WAIT_PASSENGER.equals(answer)) return CompanionActionResult.ok("Подожду.");
        if (RESUME.equals(answer) && (pausedAfloat || waitingForExit))
            return CompanionActionResult.blocked("Укажи новый курс или скажи «причаль».");
        boolean wasPaused = pausedByPlayer;
        pausedByPlayer = false;
        passengerReady = true;
        motion.resume(player.serverLevel().getGameTime());
        setPassengerTravelStatus(player.serverLevel());
        return CompanionActionResult.ok(awaitingCourse && turn == null ? "Куда плывём?"
                : wasPaused ? "Продолжаю по выбранному маршруту." : "Поехали.");
    }

    private void setPassengerTravelStatus(ServerLevel level) {
        owner.workStatus(awaitingCourse ? "Жду указания курса." : "Везу тебя на лодке.");
        work.deadline = docking ? level.getGameTime() + LIMIT_SECONDS * 20L : Long.MAX_VALUE;
    }

    private boolean passengerAboard(Boat seat) {
        if (!passengerRide || waitingForExit) return true;
        var player = owner.getOwnerPlayer();
        if (player != null && player.getVehicle() == seat) {
            if (!passengerJoined) {
                brake(seat);
                owner.workStatus(READY_STATUS);
                owner.autonomySay(awaitingCourse && turn == null ? "Готов? Куда плывём?" : "Готов?", false);
                work.deadline = Long.MAX_VALUE;
            }
            passengerJoined = true;
            return true;
        }
        brake(seat);
        if (passengerJoined) {
            passengerJoined = false;
            passengerReady = false;
            readyOnTurn = false;
            work.deadline = owner.level().getGameTime() + LIMIT_SECONDS * 20L;
            owner.workStatus("Жду тебя на втором месте в лодке.");
        }
        return false;
    }

    /** The vehicle ticks first. Give its vanilla movement and paddle animations the input for the next tick. */
    void rideTick(ServerLevel level, Boat seat) {
        if (!riding(seat) || !valid(level)) return;
        if (takesRearSeat()) {
            work.finish(true, CompanionBoatSeats.passengerResult(seat, owner.getOwnerPlayer()));
            return;
        }
        if (seat.getControllingPassenger() != owner || !owns(owner, seat)) {
            seat.getPersistentData().remove(MARK);
            owner.stopRiding();
            boat = null;
            work.finish(false, "У лодки теперь другой рулевой. Остановился.");
            return;
        }
        if (!passengerAboard(seat) || checkTurn(level) || pausedByPlayer || passengerRide && !passengerReady || awaitingCourse || pausedAfloat) return;
        var dock = search instanceof CompanionBoatChannelRoute channel ? channel.dockIfSeen(level, seat) : null;
        if (dock != null) { planTurn(dock, true, null); return; }
        var step = motion.tick(owner, level, seat, search, passengerRide && !docking, this::rememberWater);
        switch (step) {
            case ROWING, SEARCHING -> { }
            case NO_ROUTE, BLOCKED -> {
                boolean blocked = step == CompanionBoatMotion.Step.BLOCKED;
                if (cruising()) {
                    if (!(blocked || search instanceof CompanionCoastRoute) || !replan(level, seat)) pauseCruise(seat);
                } else work.finish(false, blocked ? "Лодка дальше не проходит. Остановился." : refusalMessage());
            }
            case ARRIVED -> arrive(level, seat);
        }
    }

    private void arrive(ServerLevel level, Boat seat) {
        if (passengerRide && !docking) {
            pausedAfloat = true;
            brake(seat);
            owner.workStatus("У цели. Жду твою команду.");
            var arrival = search instanceof CompanionBoatChannelRoute channel ? channel.arrival() : null;
            owner.autonomySay(arrival == null ? "Мы у цели. Скажи «причали» или укажи новый курс." : arrival, false);
            return;
        }
        Vec3 bank = CompanionBoatRoute.bank(owner, level, seat.position(), search.bankDirection());
        if (bank == null || bank.distanceToSqr(search.landing()) > 2.25) {
            work.finish(false, "У выбранного берега теперь нельзя безопасно выйти.");
            return;
        }
        var player = owner.getOwnerPlayer();
        if (passengerRide && player != null && player.getVehicle() == seat) {
            brake(seat);
            if (!waitingForExit) {
                waitingForExit = true;
                work.deadline = Long.MAX_VALUE;
                owner.workStatus("Приплыли. Жду, пока ты выйдешь.");
                owner.autonomySay("Приплыли. Выходи на берег.", false);
            }
            return;
        }
        if (!stepOut(seat, bank)) { work.finish(false, "Не смог выйти из лодки."); return; }
        landing = bank;
        if (borrowed) {
            seat.getPersistentData().remove(MARK);
            work.finish(true, trip() + ", вышел на берег и оставил лодку на воде.");
        } else {
            recoverUntil = level.getGameTime() + 200;
            owner.workStatus("На берегу. Забираю лодку.");
        }
    }

    private void rememberWater(Vec3 point) {
        if (point.equals(traveled.peekLast())) return;
        traveled.addLast(point);
        if (traveled.size() > 96) traveled.removeFirst();
    }

    private boolean replan(ServerLevel level, Boat seat) {
        if (!(search instanceof CompanionCoastRoute || search instanceof CompanionBoatChannelRoute)) return false;
        var water = CompanionBoatRoute.departurePoint(owner, level, seat);
        if (water == null) return false;
        var cell = BlockPos.containing(water);
        if (coastRetry != null && coastRetry.distSqr(cell) < 16) return false;
        coastRetry = cell;
        if (search instanceof CompanionBoatChannelRoute channel) channel.restart(water);
        else if (search instanceof CompanionCoastRoute coast) coast.restart(water, motion.course(seat));
        motion.reset();
        brake(seat);
        return true;
    }

    private void pauseCruise(Boat seat) {
        pausedAfloat = true;
        brake(seat);
        owner.workStatus("Остановился на воде. Жду твою команду.");
        String blocked = search instanceof CompanionBoatChannelRoute channel ? channel.blocked() : null;
        owner.autonomySay((blocked == null ? "Дальше по этому курсу не пройти." : blocked)
                + " Стою на воде. Можешь сказать «причали» или указать другой курс.", false);
    }

    private void recover(ServerLevel level) {
        if (pickedUp) {
            String item = BuiltInRegistries.ITEM.getKey(drop.getItem().getItem()).toString();
            var facts = new CompanionActionResult.Evidence(work.activeTaskId(), ACTION, item, 1, owner.getOwnerId(), null, null);
            work.finish(CompanionActionResult.ok(trip() + ", вышел на берег и забрал лодку. Дальше я за тобой.").withEvidence(facts));
            return;
        }
        if (level.getGameTime() >= recoverUntil || drop != null && !drop.isAlive()) { leftBoat(); return; }
        if (drop != null) return;
        if (boat == null || boat.isRemoved() || boat.countPlayerPassengers() > 0 || !owns(owner, boat)
                || boat.getBoundingBox().distanceToSqr(owner.getEyePosition()) > REACH * REACH || hits >= 20) {
            leftBoat();
            return;
        }
        if (owner.fighting() || level.getGameTime() < nextHit) return;
        nextHit = level.getGameTime() + 5;
        var nearby = boat.getBoundingBox().inflate(1);
        var item = boat.getDropItem();
        var existing = new HashSet<UUID>();
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, nearby, found -> found.getItem().is(item)))
            existing.add(entity.getUUID());
        owner.getLookControl().setLookAt(boat);
        owner.swing(InteractionHand.MAIN_HAND, true);
        owner.doHurtTarget(boat);
        hits++;
        if (!boat.isRemoved()) return;
        drop = level.getEntitiesOfClass(ItemEntity.class, nearby,
                found -> found.getItem().is(item) && !existing.contains(found.getUUID())).stream().findFirst().orElse(null);
        boat = null;
        if (drop == null) { leftBoat(); return; }
        drop.getPersistentData().putUUID(RECOVERY, owner.getUUID());
        owner.loot.claim(List.of(drop));
    }

    public static void reserveBoatDrop(ItemEntityPickupEvent.Pre event) {
        ItemEntity item = event.getItemEntity();
        var data = item.getPersistentData();
        if (item.level() instanceof ServerLevel level && data.hasUUID(RECOVERY)
                && level.getEntity(data.getUUID(RECOVERY)) instanceof CompanionEntity companion
                && companion.isAlive() && companion.work.rowing != null && companion.work.rowing.drop == item)
            event.setCanPickup(TriState.FALSE);
    }

    void pickedUp(ItemEntity item) {
        if (item == drop) pickedUp = true;
    }

    private String refusalMessage() {
        if (BOARD.equals(initialAim)) return "Не смог найти безопасное место для посадки в лодку.";
        if ("island".equals(initialAim)) return "Не нашёл безопасного пути вокруг острова.";
        if (CompanionCoastRoute.isCoastal(initialAim)) return "Не нашёл безопасного пути вдоль берега.";
        return landmark == null ? NO_WAY : "У ориентира не нашёл безопасного берега.";
    }

    /** Given up, with no landing left: cancel does not start it over. */
    private void leftBoat() { landing = null; work.finish(false, "Вышел на берег, но лодку забрать не удалось."); }

    private boolean valid(ServerLevel level) {
        if (!owner.boatCrossing()) {
            work.finish(CompanionActionResult.cancelled("Самостоятельная переправа выключена. Остановился."));
            return false;
        }
        if (level.getGameTime() > work.deadline) {
            String message = waitingForBoat() ? "Так и не дождался лодки для поездки." : "Не успел закончить переправу. Остановился.";
            work.finish(CompanionActionResult.timeout(message));
            return false;
        }
        var player = owner.getOwnerPlayer();
        if (player == null || player.level() != level || !player.isAlive()) {
            work.finish(CompanionActionResult.cancelled("Потерял связь с игроком. Остановился."));
            return false;
        }
        return true;
    }

    void cancel() {
        if (drop != null) drop.getPersistentData().remove(RECOVERY);
        // Ashore, called off while he takes his boat out of the water: it is taken along all the same.
        if (landing != null && !borrowed) { owner.boatClutch.takeOver(boat, drop); return; }
        if (!(owner.level() instanceof ServerLevel level) || boat == null || !riding(boat) || boat.getControllingPassenger() != owner) return;
        brake(boat);
        if (!owner.isAlive() || passengerRide && !docking) return;
        Vec3 bank = CompanionBoatRoute.bank(owner, level, boat.position(), null);
        if (bank == null || !stepOut(boat, bank)) return;
        if (borrowed) boat.getPersistentData().remove(MARK);
        else owner.boatClutch.takeBack(boat);
    }

    private String trip() { return CompanionCoastRoute.completedTrip(search, initialAim); }

    private boolean stepOut(Boat seat, Vec3 bank) {
        brake(seat);
        owner.stopRiding();
        if (owner.isPassenger()) return false;
        owner.dismountTo(bank.x, bank.y, bank.z);
        return true;
    }

    static void brake(Boat seat) {
        seat.setPaddleState(false, false);
        seat.setDeltaMovement(0, seat.getDeltaMovement().y, 0);
    }

    private static double horizontal(Vec3 a, Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); }
    private static float yaw(Vec3 direction) { return (float)Math.toDegrees(Math.atan2(-direction.x, direction.z)); }
}
