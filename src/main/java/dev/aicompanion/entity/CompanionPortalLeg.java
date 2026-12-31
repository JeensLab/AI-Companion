package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * «Иди домой», «веди к даче» with the place in the other dimension (Overworld and Nether): he walks to the nearest portal to him that
 * he knows, steps in, and the same work goes on there to the place. The game makes a new entity of him in the other world, so the order
 * crosses as the errand's work does (CompanionErrand): a mark in memory and one in the saved data; the new entity starts the walk again
 * under the same work id. Led («веди»), he waits for the player before the portal and behind it. The order stays noted until he arrives,
 * so «продолжай» takes it up after a stop, a world left or a portal gone out.
 */
public final class CompanionPortalLeg {
    /** Farther than this from the portal the walk is a long one (CompanionTravel); nearer, CompanionPortals steps him in. */
    private static final int STEP_FROM = 48;
    /** In the Overworld a portal gone out is made up for only by one this near, as build_portal leads to (CompanionPortalBuild). */
    private static final int OTHER_WITHIN = 150;
    /** Led: by the portal he waits till the player is this close; on the way he stands when the player is left this far behind, and
     * goes on only with him nearer again, so the edge does not stop and start him. */
    private static final int BESIDE = 8, BEHIND = 16, GO_ON = 9, AT_PORTAL = 5;
    /** Farther than this the player's client may not have him, so his spoken line does not reach the chat. */
    private static final int HEARD = 64;
    /** «Веди домой» in the Nether with the player this near: they go together. */
    private static final int TOGETHER = 32;
    /** How long the led player is waited for, and how often a walk into the portal is begun anew before he gives up. */
    private static final int WAIT_TICKS = 20 * 180, TRIES = 3;
    /** A noted order older than this is not taken up by «продолжай». */
    private static final long KEPT = 20L * 60 * 30;
    private static final String KEY = "PortalLeg";
    private static final String SWITCH = "aicompanion:portal_road_enabled";
    private static final String TURN_ON = "Включи «Дорога через портал» в настройках";
    private static final Set<String> KEEPS = Set.of("go_to_place", "come", "enter_room", "hunt_mobs", "give_items", "collect_smelt");
    private static final Set<Long> CROSSING = ConcurrentHashMap.newKeySet();
    private static final AtomicLong TOKENS = new AtomicLong(1);

    private final CompanionEntity c;
    /** The noted order: null when there is none. */
    private String name;
    private boolean led;
    private long at;
    /** The order being taken now is «веди»; consumed by {@link #started}. */
    private boolean asked;
    /** The order being taken now has more to do where the player is, so it takes no portal. */
    private boolean stays;
    /** Before the crossing: the portal he walks to and the world behind it; null gate when no leg is on. */
    private BlockPos gate;
    private ResourceKey<Level> to;
    /** This walk came through a portal: the game's wait after a crossing is kept up, so he is not pushed back. */
    private boolean crossed;
    private long waitingSince;
    /** «Жду тебя» was said: once before the portal, however often the player falls behind, and anew each time he goes back through it. */
    private boolean told;
    private int tries;
    /** The portal of the noted order: lit again, he knows it again, wherever he stands. */
    private BlockPos last;
    /** On the old entity: the crossing's mark and work. On the new one: the work to take up on its first tick. */
    private long token, crossingWork, arrivedWork;
    private boolean lostInTransit;

    CompanionPortalLeg(CompanionEntity c) { this.c = c; }

    /** The player's switch, kept on him like the chunk loading one: it outlives the new entity of a crossing and a reload. */
    public static void setOn(ServerPlayer player, boolean on) { player.getPersistentData().putBoolean(SWITCH, on); }

    private static boolean roadOn(ServerPlayer owner) {
        return owner == null || !owner.getPersistentData().contains(SWITCH) || owner.getPersistentData().getBoolean(SWITCH);
    }

    /** The walk under way takes a portal: the plan queue gives it more time than a walk in one dimension. */
    public static boolean on(CompanionEntity c) { return c != null && c.portals.leg.walking(); }

    /** A place in another dimension: the walk through a portal, or the old refusal with what can be done about it. */
    static CompanionEntity.PlaceTarget across(CompanionEntity c, ResourceKey<Level> world, BlockPos pos, String name, boolean home, String refusal) {
        ServerLevel level = (ServerLevel) c.level();
        // A goal carries nothing of its own through a portal (the spare home of the diamonds): the store after it would be refused there.
        if (!pair(level.dimension(), world) || c.portals.leg.stays || CompanionEvents.goalDispatching()) return CompanionEntity.PlaceTarget.refused(refusal);
        if (!roadOn(c.portals.leg.owner(level))) return CompanionEntity.PlaceTarget.refused(refusal + " Дорога через портал выключена. " + TURN_ON + ", тогда пройду.");
        BlockPos known = portal(c, level);
        if (known == null) return CompanionEntity.PlaceTarget.refused(refusal + " Горящего портала туда я не знаю: проведи меня мимо него — запомню.");
        if (tooFar(c, level, known)) return CompanionEntity.PlaceTarget.refused(refusal + " До портала отсюда далеко: скажи «веди к порталу», а от него дойду.");
        // The same switch as for the errand into the Nether: on the far side with no player he would freeze.
        if (!CompanionErrand.holdsChunks(c, level)) return CompanionEntity.PlaceTarget.refused(refusal + " Включи «Работа вдали от игрока», тогда пройду порталом.");
        return new CompanionEntity.PlaceTarget(pos, name, home, "", world);
    }

    private static boolean pair(ResourceKey<Level> from, ResourceKey<Level> to) {
        return from == Level.OVERWORLD && to == Level.NETHER || from == Level.NETHER && to == Level.OVERWORLD;
    }

    /** Why the place cannot be reached without crossing, or "": for work that does not go through portals (a haul home). */
    static String onFoot(CompanionEntity.PlaceTarget target) {
        if (target.across() != null) return "Дом в другом измерении (" + CompanionWorldNames.worldName(target.across()) + "), пешком отсюда туда не дойти.";
        // The advice about a portal is for a walk: no other work goes through it.
        int end = target.refusal().indexOf("не дойти.");
        return end < 0 ? target.refusal() : target.refusal().substring(0, end + "не дойти.".length());
    }

    /** ponytail: the long walk (CompanionTravel) is not proven over lava, so in the Nether only a short one; the far way is «веди к порталу». */
    private static boolean tooFar(CompanionEntity c, ServerLevel level, BlockPos gate) {
        return level.dimension() == Level.NETHER && c.blockPosition().distSqr(gate) > STEP_FROM * STEP_FROM;
    }

    private static BlockPos portal(CompanionEntity c, ServerLevel level) {
        return foot(level, CompanionPortalBuild.known(c, level, c.blockPosition(), Integer.MAX_VALUE));
    }

    /** The bottom of the portal's column, where its chunk can be read: one seen from above is remembered by its top. */
    private static BlockPos foot(ServerLevel level, BlockPos known) {
        while (known != null && level.hasChunkAt(known) && level.getBlockState(known.below()).is(Blocks.NETHER_PORTAL)) known = known.below();
        return known;
    }

    void ask(String slot) {
        asked = dev.aicompanion.client.PlannedAction.LEAD.equals(slot);
        stays = dev.aicompanion.client.CompanionPlaceSpeech.SLOT_STAY.equals(slot);
    }

    /** «Пошли домой», «иди домой» said beside him in the Nether: the player is taken along, not left there. */
    void leadHome() {
        if (!(c.level() instanceof ServerLevel level) || level.dimension() != Level.NETHER) return;
        ServerPlayer owner = owner(level);
        if (owner != null && owner.level() == level && c.closerThan(owner, TOGETHER)) asked = true;
    }

    /** The walk to a place begins: with a portal on the way or not. */
    void started(CompanionEntity.PlaceTarget target) {
        boolean lead = asked;
        asked = false;
        gate = null; crossed = false; waitingSince = 0; tries = 0; told = false;
        if (target.across() == null) {
            // The rest of a noted order (after the crossing, or «продолжай») keeps it; another place replaces it.
            if (target.name().equals(name)) led = lead;
            else name = null;
            return;
        }
        ServerLevel level = (ServerLevel) c.level();
        // The errand's record would be lifted on the other side, and its «follow» would call the walk off.
        c.errand.drop();
        name = target.name(); led = lead; at = level.getGameTime(); to = target.across(); gate = portal(c, level); last = gate;
        c.autonomySay("Это " + (to == Level.NETHER ? "в Незере" : "в верхнем мире") + " — пойду через портал у " + gate.toShortString() + ".", true);
    }

    /** The walk to the portal is on: CompanionPortals neither drives it nor takes the player's leaving for a parting. */
    boolean walking() { return gate != null; }

    /** Led on behind the portal: one who goes back through it is waited for, and told so here. */
    boolean waitsBeyond() { return crossed && led; }

    /** The portal he walks to, or null. */
    BlockPos gate() { return gate; }

    /** The work's tick; true while the portal (or the wait behind it) is in the way of the walk to the place. */
    boolean step(ServerLevel level) {
        if (crossed) {
            c.setPortalCooldown();
            ServerPlayer owner = owner(level);
            if (!led) return false;
            boolean met = waitingSince < 0;
            // One who goes back through the portal is waited for again.
            if (!together(level, owner)) return true;
            // Both are over: from here he waits for one left behind as on any led walk.
            if (!met) c.work.escort.follow();
            return false;
        }
        if (gate == null) return false;
        // Switched off on the way: not through; the order stays noted for «продолжай».
        if (!roadOn(owner(level))) { c.work.finish(false, "Дорогу через портал выключили — туда не пойду. " + TURN_ON + " и скажи «продолжай»."); return true; }
        if (level.hasChunkAt(gate) && !level.getBlockState(gate).is(Blocks.NETHER_PORTAL)) {
            c.portals.stop();
            gate = portal(c, level);
            // Another one in his place is one he would walk to anyway: not across the world in silence.
            int near = level.dimension() == Level.NETHER ? STEP_FROM : OTHER_WITHIN;
            if (gate == null || c.blockPosition().distSqr(gate) > near * near) { c.work.finish(false, "Портал по дороге погас или сломан, другого поблизости я не знаю. Зажги его и скажи «продолжай»."); return true; }
            String other = "Тот портал погас — пойду через другой, у " + gate.toShortString() + ".";
            c.autonomySay(other, true);
            // A player who is far off or across does not see him speak.
            ServerPlayer away = owner(level);
            if (away != null && (away.level() != level || !c.closerThan(away, HEARD))) away.sendSystemMessage(Component.literal(c.getName().getString() + ": " + other));
        }
        gate = foot(level, gate);
        ServerPlayer owner = owner(level);
        if (led && (owner == null || owner.level().dimension() != to) && waits(level, owner)) return true;
        c.work.owner.workStatus("Иду к порталу у " + gate.toShortString() + ".");
        if (!c.portals.walking() && c.blockPosition().distSqr(gate) > STEP_FROM * STEP_FROM) {
            if (c.travel().toward(gate, 2) == CompanionTravel.Step.FAILED) c.work.finish(false, "Не смог дойти до портала у " + gate.toShortString() + ".");
            return true;
        }
        if (!c.portals.walking()) {
            if (++tries > TRIES) { c.work.finish(false, "Не смог дойти до портала у " + gate.toShortString() + "."); return true; }
            c.travel().reset();
            c.portals.goTo(level, gate);
        }
        c.portals.walk();
        return true;
    }

    /** Led, before the portal: the player left behind is waited for, on the way and by the portal; true while he stands. */
    private boolean waits(ServerLevel level, ServerPlayer owner) {
        boolean here = owner != null && owner.level() == level;
        boolean stands = c.blockPosition().closerThan(gate, AT_PORTAL) ? !here || !c.closerThan(owner, BESIDE)
                : !here || !c.closerThan(owner, waitingSince == 0 ? BEHIND : GO_ON) && owner.blockPosition().distSqr(gate) > c.blockPosition().distSqr(gate);
        if (!stands) { waitingSince = 0; return false; }
        // The walk begun again after a wait is no new try.
        tries = 0;
        c.portals.stop();
        c.travel().reset();
        c.getNavigation().stop();
        wait(level, owner, "Жду тебя, пойдём к порталу.");
        return true;
    }

    /** Led, behind the portal: true once the player has come over; till then he waits where he came out. */
    private boolean together(ServerLevel level, ServerPlayer owner) {
        if (owner != null && owner.level() == level) { waitingSince = -1; return true; }
        if (waitingSince < 0) { waitingSince = 0; told = false; c.travel().reset(); }
        c.getNavigation().stop();
        wait(level, owner, "Я по ту сторону портала, жду тебя.");
        return false;
    }

    private void wait(ServerLevel level, ServerPlayer owner, String line) {
        // Waiting is neither a stall nor time off the work's limit: the wait has its own end.
        c.work.progress.waiting();
        c.work.deadline++;
        c.workStatus("Жду тебя у портала.");
        if (!told && owner != null) {
            told = true;
            owner.sendSystemMessage(Component.literal(c.getName().getString() + ": " + line));
        }
        if (waitingSince == 0) waitingSince = level.getGameTime();
        else if (level.getGameTime() - waitingSince > WAIT_TICKS) {
            c.work.finish(false, "Не дождался тебя у портала. Скажи «продолжай», когда будешь рядом.");
        }
    }

    private ServerPlayer owner(ServerLevel level) {
        return c.getOwnerId() == null ? null : level.getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    /** He is at the place: nothing is left of the order. */
    void done() { name = null; crossed = false; }

    /** The work ended some other way: the walk to the portal ends with it, the order stays noted. */
    void cancelled() {
        if (gate != null) c.portals.stop();
        gate = null; crossed = false;
    }

    /** Another work order of the player replaces the noted one; a walk to him, a hand-over, a fight or a deed of his own does not. */
    void replacedBy(String action) {
        if (!KEEPS.contains(action) && !c.autonomy.running() && !CompanionEvents.goalDispatching()) name = null;
    }

    /** When the walk «продолжай» would take up was ordered (work begun after it drops it); {@code Long.MIN_VALUE} when there is none. */
    long brokenAt() { return name == null || c.level().getGameTime() - at > KEPT ? Long.MIN_VALUE : at; }

    /** «Продолжай»: the walk that was broken off, or null when there is none. */
    CompanionActionResult resume() {
        if (name == null || c.level().getGameTime() - at > KEPT) return null;
        if (c.hasActiveWorkOrder()) return CompanionActionResult.blocked("Сначала закончу текущую работу.");
        asked = led;
        if (last != null && c.level() instanceof ServerLevel level && level.hasChunkAt(last) && level.getBlockState(last).is(Blocks.NETHER_PORTAL)) c.rememberObserved(last);
        CompanionActionResult result = c.goToPlace(name);
        asked = false;
        // Taken up behind the portal, a led walk is led on: the player is waited for there as after the crossing.
        if (led && result.success() && c.work.isActive()) {
            if (gate == null) { crossed = true; waitingSince = 0; } else c.work.escort.begin();
        }
        return result;
    }

    /** CompanionEntity.changeDimension, before the game saves him: the mark, when it is this walk's portal. */
    void crossing(ServerLevel destination) {
        if (gate == null || destination.dimension() != to) return;
        token = TOKENS.getAndIncrement();
        CROSSING.add(token);
        crossingWork = c.work.taskId;
    }

    /** After the game is done with the crossing, however it went. */
    void crossed() {
        CROSSING.remove(token);
        token = 0;
    }

    boolean arriving(long workId) { return arrivedWork != 0 && arrivedWork == workId; }

    boolean lostInTransit() { return lostInTransit; }

    void save(CompoundTag tag) {
        if (name == null) return;
        CompoundTag leg = new CompoundTag();
        leg.putString("Name", name);
        leg.putBoolean("Led", led);
        leg.putLong("At", at);
        if (last != null) leg.putLong("Portal", last.asLong());
        if (token != 0) { leg.putLong("Token", token); leg.putLong("Work", crossingWork); }
        tag.put(KEY, leg);
    }

    /** True when this entity is the one the game made out of the crossing: its work goes on, it is not lost with a world. */
    boolean load(CompoundTag tag) {
        name = null; gate = last = null; crossed = false; token = arrivedWork = 0; lostInTransit = false;
        if (!tag.contains(KEY)) return false;
        CompoundTag leg = tag.getCompound(KEY);
        name = leg.getString("Name"); led = leg.getBoolean("Led"); at = leg.getLong("At");
        last = leg.contains("Portal") ? BlockPos.of(leg.getLong("Portal")) : null;
        if (!leg.contains("Token")) return false;
        if (!CROSSING.remove(leg.getLong("Token"))) { lostInTransit = true; return false; }
        arrivedWork = leg.getLong("Work");
        return true;
    }

    /** Every tick, one comparison without a crossing: on the new entity's first, the walk begins again under its old work id. */
    void tick(ServerLevel level) {
        if (arrivedWork == 0) return;
        long work = arrivedWork;
        arrivedWork = 0;
        // The portal he came out of is the way back.
        CompanionPortalBuild.known(c, level, c.blockPosition(), 0);
        c.work.taskId = work - 1;
        asked = led;
        CompanionActionResult result = c.goToPlace(name);
        if (c.work.isActive()) { crossed = true; waitingSince = 0; return; }
        c.work.taskId = work;
        c.work.results.record(work, result);
    }
}
