package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The fight with the dragon as a partner takes his part of it: Oleg shoots the crystals on the pillars that heal it, then the dragon itself
 * ({@link CompanionDragonArrows}), and hits it with his blade once it sits on the portal ({@link CompanionDragonBlade}). A reflex like the bow in a fight, no step of a plan and no model: while a dragon
 * lives near him, a crystal the game put there (it shows its base; one the player set down does not) gets his arrows. Following the
 * player he walks to where an arrow gets to it; told to stay or to guard, he shoots only from where he is. An order of the player
 * comes first.
 */
public final class CompanionEndCrystals {
    /** A dragon this near is the fight on: it never leaves the island, whose pillars stand some 42 blocks round its middle. */
    private static final double FIGHT_RANGE = 192;
    /** How far round him crystals are looked for: from the island's edge, the pillars on its far side. */
    private static final double SEEK = 160;
    /** How often the flight to the crystal is worked out again: it takes a few thousand steps of an arrow. */
    private static final int FLIGHT_EVERY = 10;
    /**
     * A crystal blows up with power 6, which hurts out to twice that (ExplosionDamageCalculator): at eight blocks some 20 health. So
     * nobody is to be nearer than this when one is shot, a player, Oleg, the player's pets; four blocks of it for what a player climbing
     * beside a pillar covers while a lob is in the air (one to four seconds).
     */
    private static final double BLAST = 16;
    /**
     * Where he shoots a crystal from when not from where he stands: this far from its pillar's middle on his side, one after the other.
     * Too near a tall wide pillar no lob gets over its edge (the pitch stops at 85°), too far the arrow does not reach.
     */
    private static final double[] STANDS = {22, 32, 14};
    /**
     * What a crystal may cost before he leaves it to the player: arrows, and ticks of this reflex spent on it. Each arrow waits for the
     * last to come down, so the ticks hold eight lobs of some eighty ticks (a draw, then seven of flight + 6) and a walk to a stand.
     */
    private static final int ARROWS_PER_CRYSTAL = 8, TICKS_PER_CRYSTAL = 20 * 40;
    /** This far off the place he found no way from, there may be one: out of the pocket or over the bridge from the platform the End begins on. */
    private static final int OFF_THE_PLACE = 16;
    /** How much later than its worked-out flight an arrow may land, the bow's spread; one tick more comes with the path's start. */
    private static final int LANDING_SLACK = 5;
    /** The dragon is looked for once a second: the lookup goes over every entity of the world. */
    private static final int FIGHT_CHECK_EVERY = 20;
    private static final int LINES_KEPT = 16;
    /** Aloud, unlike the lines of the fight: with no key too, and at once. */
    public static final String WON = "Всё, дракону конец! Мы его завалили!";

    final CompanionEntity c;
    /** The dragon itself, when no crystal is his to shoot. */
    final CompanionDragonArrows dragon;
    /** And its blade, once it sits. */
    final CompanionDragonBlade blade;
    /** The crystals in iron bars: he opens the cage, then it is shot like the others. */
    final CompanionCrystalCage cage;
    /** The ones no arrow of his is for: broken by hand from a column beside (issue 388). */
    final CompanionCrystalBlow hand;
    private EndCrystal crystal;
    /** The stand he walks to for this crystal, its number in STANDS, and where it is once worked out. */
    private int standIndex;
    private BlockPos stand;
    private CompanionArrowFlight.Flight flight;
    private int flightAt, scannedAt, fightCheckedAt = -FIGHT_CHECK_EVERY, worked, spent, landsAt;
    /** A pillar's crystal stands, his to shoot or not. */
    private boolean crystalsLeft;
    /** The living dragons of his world, as last looked for. */
    List<EnderDragon> dragons = List.of();
    /** {@link #heldByHealth} as last looked at. */
    private boolean held;
    private int heldAt = -FIGHT_CHECK_EVERY;
    private boolean fight, shooting, chosenTold, toldStart, toldDone, toldCaged, toldLeft, toldCutOff, toldHeld, toldCage, toldHurt;
    /** He came to a stand of this crystal: it was tried from there, and not only out of his way. */
    private boolean reached;
    /** The player's «стоп» in this fight: no crystal until his next order, or the next fight. */
    private boolean stopped;
    /** Crystals that went while he was shooting at them: only then are the crystals «his» to report as shot down. */
    private int broke;
    /** The most of them he has seen standing in this fight. */
    private int most;
    private static final String LATER = "К остальным кристаллам пока не подобраться — пробую дальше. С луком и стрелами было бы быстрее.";
    private static final String NO_WAY = "Не могу пройти к столбу у кристалла — пробую дальше. С луком и стрелами было бы быстрее.";
    /** What he said he lacks with no arrow to shoot, the numbers left out: each said once, wherever he walks, till «продолжай». */
    private final Set<String> toldNoBow = new HashSet<>();
    /** Crystals no arrow of his got to from any stand, or that cost too much: the player's now. */
    private final Set<UUID> left = new HashSet<>();
    /** Following, the crystals with no way to any stand: where he found none, and the ticks they had cost by then, so that a crystal is not walked for without end. */
    private record CutOff(BlockPos from, int worked) { }
    private final Map<UUID, CutOff> cutOff = new HashMap<>();
    /** Where he was when the flight to a kept crystal was last tried. */
    private BlockPos looked;
    /** Not following, the crystals no arrow gets to from where he stands, tried again once he is somewhere else. */
    private final Set<UUID> notFromHere = new HashSet<>();
    private BlockPos tried;
    private final List<String> said = new ArrayList<>();

    static final String HURT = "Я ранен, а есть нечего: так в бой не полезу. Дай еды — подлечусь и возьмусь.";

    CompanionEndCrystals(CompanionEntity c) { this.c = c; dragon = new CompanionDragonArrows(c); blade = new CompanionDragonBlade(c); cage = new CompanionCrystalCage(c); hand = new CompanionCrystalBlow(c); }

    /** The lines this reflex said, last ones kept. */
    public static List<String> said(CompanionEntity c) { return List.copyOf(c.endCrystals.said); }

    /** What the reflex is doing now, for a test that has to name why a fight did not go on. */
    public static String state(CompanionEntity c) { return c.endCrystals.state(); }

    /** The player's switch for breaking a crystal by hand, sent by the client like the others. */
    public static void setByHand(CompanionEntity c, boolean on) { c.endCrystals.hand.setOn(on); }

    private String state() {
        return "fight=" + fight + ", stopped=" + stopped + ", crystal=" + (crystal == null ? "-" : crystal.blockPosition().toShortString())
                + ", stand=" + standIndex + "/" + (stand == null ? "-" : stand.toShortString())
                + ", flight=" + (flight != null) + ", worked=" + worked + ", spent=" + spent
                + ", left=" + left.size() + ", cutOff=" + cutOff + ", notFromHere=" + notFromHere.size() + ", cage=" + cage.state() + ", hand=" + hand.state();
    }

    /** He is at a crystal or the dragon now: the bow is his weapon, whatever blade the player chose (CompanionEquipment.selectWeaponForCombat). */
    boolean shooting() { return shooting || dragon.shooting(); }

    /** Whether the reflex is at a crystal now, for a test that watches the next fight start. */
    public static boolean shooting(CompanionEntity c) { return c.endCrystals.shooting; }

    /**
     * The player's order as CompanionAutonomy.playerOrder takes it (a word about his goal, his home or his own deeds is none): «стоп»
     * leaves the crystals alone, any other sets him at them again.
     */
    void playerOrder(String action) {
        stopped = "stop".equals(action);
        // «Продолжай» asks what holds him: what he lacks is said again.
        if ("goal_resume".equals(action)) { toldNoBow.clear(); toldCaged = false; }
    }

    /**
     * A crystal to go for now: the fight is on, no order of the player runs nor his «стоп», he has a bow and arrows, and a crystal he
     * can try stands. Not following the player (told to stay or to guard), only while an arrow gets to it from where he is.
     */
    boolean wanted() {
        if (!hisFight()) { cage.release(); hand.drop(); return false; }
        ServerLevel level = (ServerLevel) c.level();
        // The crystals are looked over with the flight, not every tick: the box is some four hundred chunks wide, and a flight that
        // fails flies all its pitches. So also with no crystal at hand (guarding a walking player, none to be hit from here).
        // Begun by hand, he sees it through: from up his column the arrows' look at it would differ every step.
        if (hand.working() && hand.allowed() && !(hand.forWantOfArrows() && c.archery.armed())) return true;
        hand.drop();
        if (c.tickCount - scannedAt < FLIGHT_EVERY) return cage.working() || crystal != null && crystal.isAlive() && (c.following || flight != null) && c.archery.armed();
        scannedAt = c.tickCount;
        if (crystal != null && !crystal.isAlive()) { if (spent > 0) broke++; crystal = null; }
        if (c.following || !c.blockPosition().equals(tried)) { notFromHere.clear(); tried = c.blockPosition(); }
        List<EndCrystal> standing = standing(level);
        crystalsLeft = !standing.isEmpty();
        most = Math.max(most, standing.size());
        List<EndCrystal> caged = shut(level, standing);
        EndCrystal next = standing.stream().filter(one -> !caged.contains(one) && !left.contains(one.getUUID()) && !notFromHere.contains(one.getUUID()) && !cutOff(one))
                .sorted(Comparator.comparingDouble(c::distanceToSqr)).filter(one -> !friendBy(one)).findFirst().orElse(null);
        if (next == null) next = reachedSince(level, standing, caged);
        if (next == null) {
            crystal = null;
            // Those the arrows have given up on, by hand, before a word of one held or of the player's share while he goes for one.
            List<EndCrystal> given = standing.stream().filter(one -> !caged.contains(one) && (left.contains(one.getUUID()) || cutOff(one)) && !friendBy(one)).toList();
            if (!cage.working() && byHand(level, given, "Стрелой не взять — залезу рядом и разобью.")) return true;
            // One with a friend by it waits, at no cost to it: nothing to sum up while it does.
            if (standing.stream().anyMatch(one -> !caged.contains(one) && !left.contains(one.getUUID()) && friendBy(one))) {
                if (!toldHeld) { toldHeld = true; say("Не стреляю: у кристалла кто-то из своих, взрывом заденет."); }
                return false;
            }
            // Some only out of reach from where he was told to stay: nothing to report yet.
            if (standing.stream().anyMatch(one -> notFromHere.contains(one.getUUID()))) return false;
            // Told how many are the player's once all have been tried from where a way leads to them.
            boolean later = standing.stream().anyMatch(this::cutOff);
            if (later && !toldCutOff) {
                toldCutOff = true;
                // «Come closer» would be nonsense right under it.
                say(standing.stream().anyMatch(one -> cutOff(one) && c.distanceTo(one) < BLAST)
                        ? "Отсюда кристалл не достать: меня взрывом накроет. Отойдём — собью."
                        : "Отсюда до кристаллов не достать. Подойдём ближе — собью.");
            }
            long unreached = standing.stream().filter(one -> left.contains(one.getUUID())).count();
            if (broke > 0 && unreached == 0 && !later && !toldLeft && !toldDone) { toldDone = true; say(broke >= most ? "Кристаллы на колоннах сбил." : "Кристаллов на колоннах больше нет."); sayNext(); }
            if (unreached > 0 && !later && !toldLeft && !hand.waits(level, given)) { toldLeft = true; say(count((int) unreached) + " стрелой не достать — " + (unreached == 1 ? "он" : "они") + " на тебе."); sayWants(level, given); }
            if (!caged.isEmpty() && cage.take(level, caged)) {
                if (!toldCage) { toldCage = true; say("Кристалл в клетке. Залезу и выломаю решётку."); }
                return true;
            }
            if (!caged.isEmpty() && !toldCaged && !cage.can(level, caged)) { toldCaged = true; say(cagedSays(level, caged)); }
            return false;
        }
        cage.release();
        if (!c.archery.armed()) {
            List<EndCrystal> open = standing.stream().filter(one -> !caged.contains(one) && !friendBy(one)).toList();
            if (byHand(level, open, "Стрелять нечем — залезу рядом и разобью.")) { crystal = null; return true; }
            // Not while he only waits to climb.
            // Nor while his wounds and an empty bag are the reason: that is told in its own words (tellHurt).
            if (!hand.waits(level, open) && !CompanionEating.starved(c)) sayNoBow(level, open);
            return false;
        }
        toldNoBow.clear();
        if (next != crystal) {
            crystal = next; standIndex = 0; stand = null; flight = null; flightAt = c.tickCount - FLIGHT_EVERY; spent = landsAt = 0;
            CutOff before = cutOff.get(crystal.getUUID());
            worked = before == null ? 0 : before.worked();
            chosenTold = reached = false;
        }
        if (c.tickCount - flightAt >= FLIGHT_EVERY) {
            flight = CompanionArrowFlight.toward(level, new Vec3(c.getX(), c.getEyeY() - .1, c.getZ()), crystal.getBoundingBox());
            flightAt = c.tickCount;
        }
        if (c.following || flight != null && !inBlast()) return true;
        // Told to stay or to guard: this one is out of reach from here, the next scan tries the next.
        notFromHere.add(crystal.getUUID());
        crystal = null;
        return false;
    }

    /** Those behind bars, for the arrows: with none to shoot, a pickaxe or what makes one, and bars his to break, the blow takes them like the others. */
    private List<EndCrystal> shut(ServerLevel level, List<EndCrystal> standing) {
        return !c.archery.armed() && cage.on() && (CompanionPillarPlan.hasPickaxe(c.temporaryPillar) || hand.canMakePickaxe(level)) ? List.of()
                : standing.stream().filter(one -> cage.shut(level, one)).toList();
    }

    private int noBowAt;

    /** What is left is the player's, or his with what he names. */
    private void sayNoBow(ServerLevel level, List<EndCrystal> open) {
        // What he lacks is looked for by every crystal's columns: not ten times over for a line told already.
        if (open.isEmpty() || !toldNoBow.isEmpty() && c.tickCount - noBowAt < 40) return;
        noBowAt = c.tickCount;
        // The dragon keeps him off them for long: he has not given them up, and does not say he has.
        boolean later = hand.hopes(level, open);
        String wants = later ? "" : hand.wants(level, open), key = later ? hand.shutOut() ? NO_WAY : LATER : wants.replaceAll("\\d+", "");
        if (!toldNoBow.add(key)) return;
        if (later) { say(key); return; }
        say(broke == 0 ? "Нечем сбивать кристаллы: нужны лук и стрелы." : (open.size() == 1 ? "Последний кристалл" : "Остальные кристаллы") + " без лука не достану: дай лук и стрелы или бей сам.");
        if (!wants.isEmpty()) say(wants);
    }

    /**
     * The fight is his and only his health keeps him out of it: a column to a crystal he will not climb so wounded, a caged one that
     * waits for a meal, or the sitting dragon's head. What mends it is then worth eating ({@link CompanionEating}). Looked at once a second.
     */
    boolean heldByHealth() {
        if (c.tickCount - heldAt < FIGHT_CHECK_EVERY) return held;
        heldAt = c.tickCount;
        return held = c.following && c.getHealth() < c.getMaxHealth() && hisFight() && (cage.waitsForMeal() || !hand.working() && tooHurt());
    }

    /**
     * Too wounded for what is left of the fight, with no arrow to shoot: every column to the crystals asks for more health than he
     * has (a tall one for nearly all of it, CompanionCrystalBlow), or with none left, the blade does (CompanionDragonBlade).
     */
    boolean tooHurt() {
        if (c.getHealth() >= c.getMaxHealth() || !(c.level() instanceof ServerLevel level) || c.archery.armed()) return false;
        List<EndCrystal> standing = standing(level);
        if (standing.isEmpty()) return c.getHealth() <= CompanionDragonBlade.RESUME_HEALTH && blade.on() && !blade.engaged() && c.equipment.hasMeleeWeapon();
        List<EndCrystal> shut = shut(level, standing);
        return hand.hurts(level, standing.stream().filter(one -> !shut.contains(one) && !friendBy(one)).toList());
    }

    /** Once in a fight. Not after the goal's own word of it. */
    void tellHurt() {
        if (toldHurt) return;
        toldHurt = true;
        CompanionAgendaData.Goal goal = CompanionAgenda.goal(c.getServer(), c.ownerId);
        if (goal == null || !goal.said.endsWith(CompanionAgendaTogether.HURT_WAIT)) say(HURT);
    }

    /** With no bow he waits for the dragon to sit, and goes at it only with the player about (CompanionDragonBlade): the player is told, or he looks idle. */
    private void sayNext() {
        if (c.archery.armed() || !dragon.on() && !blade.on()) return;
        boolean sword = blade.on() && c.equipment.hasMeleeWeapon();
        say(sword ? "Теперь дракон. Пойдём к порталу: сядет — порублю." + (dragon.on() ? " Дашь лук и стрелы — буду и стрелять." : "")
                : "Бить дракона нечем: дай " + (dragon.on() ? "лук и стрелы." : "меч."));
    }

    private void sayWants(ServerLevel level, List<EndCrystal> open) {
        String wants = hand.wants(level, open);
        if (!wants.isEmpty()) say(wants);
    }

    private boolean byHand(ServerLevel level, List<EndCrystal> open, String line) {
        if (!hand.take(level, open)) return false;
        if (hand.firstClimb()) say(line);
        return true;
    }

    /**
     * «Убей дракона», «сбей кристаллы» in the middle of the fight: as «иди за мной» he drops what he is on (a guard stays if he has nothing to fight with), a long goal waits for «продолжай»,
     * and every crystal is tried anew. The answer says what comes first, or what he lacks for it.
     */
    CompanionActionResult ordered(ServerPlayer player) {
        CompanionAgenda.playerOrder(player, c, "follow"); c.goals().playerOrder("follow"); c.autonomy().playerOrder("follow");
        left.clear(); cutOff.clear(); crystal = null; cage.ordered(); hand.ordered();
        toldLeft = toldCutOff = toldHeld = false;
        ServerLevel level = (ServerLevel) c.level();
        List<EndCrystal> standing = standing(level);
        List<EndCrystal> shut = shut(level, standing);
        int caged = shut.size();
        boolean open = standing.size() > caged, bow = c.archery.armed(), sword = blade.on() && c.equipment.hasMeleeWeapon();
        boolean forDragon = dragon.on() && bow || sword;
        boolean byHand = !bow && hand.could(level, standing.stream().filter(one -> !shut.contains(one)).toList());
        // A guard holds him from walking to a stand or to the dragon: dropped, with a word of it, only for a fight he can join.
        String guard = "";
        if (!c.isProtecting()) c.setFollowing(true);
        else if (open ? bow || byHand : forDragon) { c.setFollowing(true); guard = " Охрану пока снял."; }
        String off = dragon.on() || blade.on() ? "" : " Самого дракона бить ты выключил в настройках.";
        String need = " Бить дракона нечем: дай " + (dragon.on() ? "лук и стрелы." : "меч.");
        String after = !off.isEmpty() ? off : forDragon ? "" : need;
        if (open) {
            // The answer is what the reflex would say as it starts.
            if (bow) toldStart = true; else if (byHand) hand.firstClimb(); else { toldNoBow.clear(); toldNoBow.add(need(level, standing, shut).replaceAll("\\d+", "")); }
            if (byHand && CompanionEating.starved(c)) { toldHurt = true; return CompanionActionResult.ok("Лука нет. " + HURT + after + guard); }
            if (byHand) return CompanionActionResult.ok("Лука нет — разобью мечом со столба." + after + guard);
            return bow ? CompanionActionResult.ok((after.isEmpty() ? "Бью: сначала кристаллы, потом дракона." : "Сбиваю кристаллы.") + after + guard)
                    : CompanionActionResult.blocked(("Дай лук и стрелы: кристаллы сбивать нечем. " + need(level, standing, shut)).strip());
        }
        if (caged > 0 && cage.can(level, shut)) { toldCage = true; toldCaged = false; return CompanionActionResult.ok("Остались в клетках: залезу, выломаю решётку и собью." + after + guard); }
        if (caged > 0) { toldCaged = true; return CompanionActionResult.blocked(cagedSays(level, shut) + (after.isEmpty() ? " Потом возьмусь за дракона." : after) + guard); }
        if (!off.isEmpty()) return CompanionActionResult.blocked(off.strip());
        if (dragon.on() && bow) return CompanionActionResult.ok("Бью дракона!" + guard);
        if (sword && CompanionEating.starved(c)) { toldHurt = true; return CompanionActionResult.ok(HURT + guard); }
        return sword ? CompanionActionResult.ok("Сядет на портал — порублю." + (dragon.on() ? " Дашь лук и стрелы — буду и стрелять." : "") + guard)
                : CompanionActionResult.blocked(need.strip());
    }

    private String need(ServerLevel level, List<EndCrystal> standing, List<EndCrystal> shut) { return hand.wants(level, standing.stream().filter(one -> !shut.contains(one)).toList()); }

    /** What he is at in the fight, in the words of the model's snapshot, or null. */
    String doing() {
        return !fight ? null : cage.working() ? "лезет ломать решётку вокруг кристалла" : hand.working() ? "лезет разбить кристалл вплотную" : shooting ? "сбивает кристаллы из лука" : dragon.shooting() ? "стреляет из лука по дракону" : blade.engaged() ? "рубит дракона, севшего на портал" : null;
    }

    /** The fight for the model's snapshot, once a second: the dragon, which the client's list of monsters has not, and the crystals left. */
    String forAi() {
        EnderDragon near = fight ? dragons.stream().filter(EnderDragon::isAlive).min(Comparator.comparingDouble(c::distanceToSqr)).orElse(null) : null;
        if (near == null || !(c.level() instanceof ServerLevel level)) return "";
        List<EndCrystal> standing = standing(level);
        return "; дракон Края: здоровье " + Math.round(near.getHealth()) + "/" + Math.round(near.getMaxHealth()) + (CompanionDragonArrows.flies(near) ? ", летает" : ", сел на портал")
                + "; кристаллов на колоннах " + standing.size() + ", из них в клетках " + standing.stream().filter(one -> cage.shut(level, one)).count()
                + (stopped ? "; в бой не лезет: игрок сказал «стоп»" : "");
    }

    /** Whether the blade is to go in now, asked by the ring's goal before it keeps him out (CompanionDragonBreath): the crystals first, then the blade. */
    boolean bladeLeaving() { return blade.leaving(); }
    boolean bladeIn() { return hisFight() && !crystalsLeft && blade.wanted((ServerLevel) c.level()); }

    /** The fight is on and no order of the player, nor his «стоп», keeps him out of it. The fight looked at first: its end lifts the «стоп». */
    private boolean hisFight() { return c.level() instanceof ServerLevel level && c.inventoryViewers == 0 && fightOn(level) && !stopped && (cage.climbing() || hand.climbing() || !c.hasActiveWorkOrder()) && !c.firstThrough.waiting(); }

    static boolean dragonNear(ServerLevel level, LivingEntity observer) { return near(level.getDragons(), observer); }

    private static boolean near(List<? extends EnderDragon> dragons, LivingEntity observer) {
        for (EnderDragon dragon : dragons)
            if (!dying(dragon) && dragon.distanceToSqr(observer) <= FIGHT_RANGE * FIGHT_RANGE) return true;
        return false;
    }

    /** Beaten: the game still has it alive, with one health, for the ten seconds it takes to fall to pieces. */
    private static boolean dying(EnderDragon dragon) { return dragon.isDeadOrDying() || dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.DYING; }

    private boolean fightOn(ServerLevel level) {
        if (c.tickCount - fightCheckedAt < FIGHT_CHECK_EVERY) return fight;
        fightCheckedAt = c.tickCount;
        List<EnderDragon> fought = dragons;
        dragons = List.copyOf(level.getDragons());
        boolean on = near(dragons, c);
        // By those he fought: one beaten over the portal is dead at once and no longer among the living.
        if (fight && !on && fought.stream().anyMatch(CompanionEndCrystals::dying)) { said.add(WON); c.autonomySay(WON); }
        // A fight over: the next one is told about again from the start.
        if (!on) { dragon.newFight(); blade.newFight(); cage.newFight(); hand.newFight(); toldCage = toldStart = toldDone = toldCaged = toldLeft = toldCutOff = toldHeld = toldHurt = stopped = false; toldNoBow.clear(); broke = most = 0; left.clear(); cutOff.clear(); notFromHere.clear(); crystal = null; }
        return fight = on;
    }

    /** No way led to it from here, and he is still about here: nothing new to try. */
    private boolean cutOff(EndCrystal one) {
        CutOff place = cutOff.get(one.getUUID());
        return place != null && place.from() != null && c.following && c.blockPosition().closerThan(place.from(), OFF_THE_PLACE);
    }

    /**
     * By the place he found no way from, an arrow may get to it all the same: a wall opened, a step aside. Only the nearest kept one, and only
     * on a new cell: a flight that fails flies all its pitches.
     */
    private EndCrystal reachedSince(ServerLevel level, List<EndCrystal> standing, List<EndCrystal> caged) {
        if (c.blockPosition().equals(looked) || !c.archery.armed()) return null;
        looked = c.blockPosition();
        EndCrystal near = standing.stream().filter(one -> !caged.contains(one) && !left.contains(one.getUUID()) && cutOff(one) && !friendBy(one))
                .min(Comparator.comparingDouble(c::distanceToSqr)).orElse(null);
        // Nor while he is inside its blast: he would only walk to the same stands again.
        if (near == null || c.distanceTo(near) < BLAST || CompanionArrowFlight.toward(level, new Vec3(c.getX(), c.getEyeY() - .1, c.getZ()), near.getBoundingBox()) == null) return null;
        // The mark off, the ticks it has cost kept.
        cutOff.put(near.getUUID(), new CutOff(null, cutOff.get(near.getUUID()).worked()));
        return near;
    }

    private List<EndCrystal> standing(ServerLevel level) {
        return level.getEntitiesOfClass(EndCrystal.class, c.getBoundingBox().inflate(SEEK), CompanionEndCrystals::pillars);
    }

    /** One of the pillars': the game sets them with their base shown; a player's own (EndCrystalItem) has none. */
    private static boolean pillars(EndCrystal crystal) {
        return crystal.isAlive() && crystal.showsBottom() && !crystal.isInvulnerable();
    }

    /** « Или дай кирку и блоки на столб: 12 — залезу сам.»: only what he lacks, a meal when it is his wounds alone, and nothing when it is not his to do. */
    private String cageWants(ServerLevel level, List<EndCrystal> caged) {
        String wants = cage.wants(level, caged);
        return wants == null ? "" : " Или дай " + (wants.isEmpty() ? "поесть" : wants) + " — залезу сам.";
    }

    /** The word on caged ones left to the player: with no arrow to shoot, what the blow lacks. */
    private String cagedSays(ServerLevel level, List<EndCrystal> caged) {
        String lacks = c.archery.armed() ? "" : hand.wants(level, caged);
        if (lacks.isEmpty()) return cagedLine(caged.size()) + cageWants(level, caged);
        return (caged.size() == 1 ? "Кристалл в клетке. " : count(caged.size()) + " в клетках. ") + lacks;
    }

    private static String cagedLine(int count) {
        if (count == 1) return "Кристалл в клетке — его только ты: залезть и разбить.";
        return count(count) + " в клетках — их только ты: залезть и разбить.";
    }

    /** «Кристалл», «Два кристалла», «5 кристаллов»: the count spelled as the lines say it. */
    private static String count(int count) {
        return switch (count) {
            case 1 -> "Один кристалл";
            case 2 -> "Два кристалла";
            case 3 -> "Три кристалла";
            case 4 -> "Четыре кристалла";
            default -> count + " кристаллов";
        };
    }

    void tick() {
        if (cage.working()) { shooting = false; c.archery.lowerBow(); cage.tick((ServerLevel) c.level()); return; }
        if (hand.working()) {
            shooting = false;
            c.archery.lowerBow();
            // One broken: what he lacks for the next is news again, as with a second pickaxe worn out.
            if (hand.tick((ServerLevel) c.level(), friendBy(hand.crystal()))) { broke++; toldNoBow.clear(); toldCaged = false; }
            return;
        }
        if (crystal == null || !crystal.isAlive()) return;
        shooting = true;
        if (!chosenTold) { chosenTold = true; event("end_crystal_chosen", ""); }
        if (!toldStart) { toldStart = true; say("Сбиваю кристаллы."); }
        // A friend came up since the last look, which drops it: no arrow, and nothing counted against it.
        if (friendBy(crystal)) return;
        // Not left while his last arrow flies: it may yet break it, and «не достать» would be said of a crystal he got.
        // Counted here, not by the clock: a fight with an enderman or an order of the player in between costs this crystal nothing.
        if (spent >= ARROWS_PER_CRYSTAL) { if (c.tickCount >= landsAt) giveUp("arrows"); return; }
        // Nor the dragon at the portal, which may hold him off every stand till it flies.
        if (!c.dragonBreath.ram.on() && ++worked > TICKS_PER_CRYSTAL) { if (c.tickCount >= landsAt) giveUp("time"); return; }
        // Inside the blast himself he walks on to a stand, or he would wait for his own leaving.
        if (flight == null || inBlast()) { if (c.following) walkToStand(); return; }
        c.travel().reset();
        c.getNavigation().stop();
        // Not while his last arrow is still on its way: a lob of sixty blocks flies longer than a draw, and one sent then is wasted if
        // that one hits (live End 14.12: 51 of 104 arrows). The next is drawn meanwhile and held till it has come down.
        if (c.archery.shootStill(crystal, flight, landsAt)) {
            spent++;
            landsAt = c.tickCount + flight.path().size() + LANDING_SLACK;
            event("end_crystal_shot", "");
        }
    }

    /**
     * Toward the next stand by the single route; the flight is tried again on the way. A stand reached with no flight, or none to be
     * got to: the next one; none left: the crystal is the player's, or with no way to any of them it waits till he is off this place.
     */
    private void walkToStand() {
        if (stand == null) {
            if (standIndex >= STANDS.length) { giveUp("stands"); return; }
            Vec3 middle = crystal.position(), from = c.position();
            double dx = from.x - middle.x, dz = from.z - middle.z, flat = Math.max(Math.sqrt(dx * dx + dz * dz), 1e-6);
            int x = (int) Math.floor(middle.x + dx / flat * STANDS[standIndex]), z = (int) Math.floor(middle.z + dz / flat * STANDS[standIndex]);
            stand = new BlockPos(x, c.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        }
        CompanionTravel.Step step = c.work.route.legs(stand, 1.5);
        if (step != CompanionTravel.Step.WALKING) {
            // A stand inside the blast is no try: he does not shoot from there.
            reached |= step == CompanionTravel.Step.NEAR && !inBlast();
            c.travel().reset();
            stand = null;
            if (!c.dragonBreath.ram.on()) standIndex++;
        }
    }

    /** Someone else the blast would hurt is near it: a player, another Oleg, a pet of his player. */
    private boolean friendBy(EndCrystal at) {
        return !c.level().getEntitiesOfClass(LivingEntity.class, at.getBoundingBox().inflate(BLAST), one -> one != c && one.isAlive()
                && !one.isSpectator() && c.archery.friend(one) && one.distanceTo(at) < BLAST).isEmpty();
    }

    private boolean inBlast() { return c.distanceTo(crystal) < BLAST; }

    private void giveUp(String why) {
        boolean noWay = why.equals("stands") && !reached && spent == 0;
        event(noWay ? "end_crystal_cut_off" : "end_crystal_left", why);
        if (noWay) cutOff.put(crystal.getUUID(), new CutOff(c.blockPosition(), worked)); else left.add(crystal.getUUID());
        crystal = null;
        stand = null;
        flight = null;
        shooting = false;
        c.archery.lowerBow();
        c.travel().reset();
        c.getNavigation().stop();
    }

    /** The journal's line on the crystal at hand: where it is and what it cost so far, for a report of a fight gone wrong. */
    private void event(String name, String why) {
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), name, "crystal", crystal.blockPosition().toShortString(), "from",
                c.blockPosition().toShortString(), "arrows", spent, "ticks", worked, "stand", standIndex, "reason", why);
    }

    void say(String line) {
        said.add(line);
        if (said.size() > LINES_KEPT) said.removeFirst();
        ServerPlayer owner = c.getOwnerPlayer();
        if (owner != null) owner.sendSystemMessage(Component.literal(c.getName().getString() + ": " + line));
    }

    /** A line of the fight the player is to hear: aloud, as {@link #WON}. */
    void shout(String line) {
        said.add(line);
        if (said.size() > LINES_KEPT) said.removeFirst();
        c.autonomySay(line, false);
    }

    void stop() {
        shooting = false;
        dragon.stop();
        blade.stop();
        c.archery.lowerBow();
        c.travel().reset();
        c.getNavigation().stop();
    }

    /** Below the fight (a foe at his side comes first), above following the player. */
    static final class CrystalGoal extends Goal {
        final CompanionEntity c;
        CrystalGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        /**
         * The crystal before the dragon, and no arrow at the dragon while any stands, the caged ones too: it heals faster than he hurts it
         * (live End, two caged ones left: 186 hits took 13 of its 200 health).
         */
        private boolean crystal, blade;
        @Override public boolean canUse() {
            crystal = c.endCrystals.wanted();
            blade = false;
            if (crystal) return true;
            if (!c.endCrystals.hisFight() || c.endCrystals.crystalsLeft) return false;
            // The sword at the sitting dragon, the bow at the flying one: never both, and the sitting one shrugs arrows off.
            blade = c.endCrystals.blade.wanted((ServerLevel) c.level());
            return blade || c.endCrystals.dragon.wanted((ServerLevel) c.level());
        }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() {
            if (crystal) { c.endCrystals.dragon.stop(); c.endCrystals.tick(); }
            else if (blade) { c.endCrystals.shooting = false; c.endCrystals.dragon.stop(); c.endCrystals.blade.tick(); }
            else { c.endCrystals.shooting = false; c.endCrystals.dragon.tick(); }
        }
        @Override public void stop() { c.endCrystals.stop(); }
    }
}
